package com.urbanpulse.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanpulse.entity.Assignment;
import com.urbanpulse.entity.Incident;
import com.urbanpulse.entity.Notification;
import com.urbanpulse.entity.User;
import com.urbanpulse.enums.AssignmentStatus;
import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.enums.Role;
import com.urbanpulse.repository.AssignmentRepository;
import com.urbanpulse.repository.IncidentRepository;
import com.urbanpulse.repository.NotificationRepository;
import com.urbanpulse.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Common page contract of the bulk reads (ADR-20, RA1): page from 0, size 20 by default and 100 at
 * most, stable order, and the capped historic map as the documented exception.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class PaginationContractTest {

    private static final LocalDateTime BASE_TIME = LocalDateTime.of(2026, 12, 1, 10, 0);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private IncidentRepository incidentRepository;

    @Autowired
    private AssignmentRepository assignmentRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private UserRepository userRepository;

    // ---------------------------------------------------------------- incidents

    @Test
    void shouldKeepIncidentsWithTheSameDateInAStableOrderAcrossPages() throws Exception {
        String category = "PAGINATION-" + UUID.randomUUID();
        List<String> ids = new ArrayList<>();
        for (int index = 0; index < 3; index++) {
            ids.add(saveIncident(category, BASE_TIME).getId().toString());
        }
        // Same createdAt for all three: only the id tie-breaker decides the order.
        List<String> expected = ids.stream().sorted().collect(Collectors.toList());

        List<String> seen = new ArrayList<>();
        for (int page = 0; page < 3; page++) {
            JsonNode body = getJson("/api/incidents?category=" + category + "&size=1&page=" + page);
            assertThat(body.get("totalElements").asInt()).isEqualTo(3);
            seen.add(body.get("content").get(0).get("id").asText());
        }

        assertThat(seen).containsExactlyElementsOf(expected);
    }

    @Test
    void shouldRejectIncidentPageLargerThanTheMaximum() throws Exception {
        mockMvc.perform(get("/api/incidents?size=101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("100")));
    }

    // ---------------------------------------------------------------- assignments

    @Test
    @WithMockUser(roles = "OPERATOR")
    void shouldPageAssignmentsNewestFirstWithTheDefaultSize() throws Exception {
        Incident incident = saveIncident("STREET", BASE_TIME);
        for (int index = 0; index < 22; index++) {
            saveAssignment(incident.getId(), "DEPT-" + index, BASE_TIME.plusHours(index));
        }

        mockMvc.perform(get("/api/incidents/" + incident.getId() + "/assignments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size", is(20)))
                .andExpect(jsonPath("$.number", is(0)))
                .andExpect(jsonPath("$.totalElements", is(22)))
                .andExpect(jsonPath("$.totalPages", is(2)))
                .andExpect(jsonPath("$.content.length()", is(20)))
                .andExpect(jsonPath("$.content[0].department", is("DEPT-21")));

        mockMvc.perform(get("/api/incidents/" + incident.getId() + "/assignments?page=1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()", is(2)))
                .andExpect(jsonPath("$.content[1].department", is("DEPT-0")))
                .andExpect(jsonPath("$.last", is(true)));
    }

    @Test
    @WithMockUser(roles = "OPERATOR")
    void shouldRejectInvalidAssignmentPage() throws Exception {
        Incident incident = saveIncident("STREET", BASE_TIME);

        mockMvc.perform(get("/api/incidents/" + incident.getId() + "/assignments?size=101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("BAD_REQUEST")));
        mockMvc.perform(get("/api/incidents/" + incident.getId() + "/assignments?page=-1"))
                .andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- notifications

    @Test
    @WithMockUser(roles = "CITIZEN")
    void shouldPageNotificationsNewestFirst() throws Exception {
        User recipient = saveUser();
        for (int index = 0; index < 25; index++) {
            saveNotification(recipient, "Aviso " + index, BASE_TIME.plusMinutes(index), index % 2 == 0);
        }

        mockMvc.perform(get("/api/notifications/user/" + recipient.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size", is(20)))
                .andExpect(jsonPath("$.totalElements", is(25)))
                .andExpect(jsonPath("$.content.length()", is(20)))
                .andExpect(jsonPath("$.content[0].title", is("Aviso 24")));

        mockMvc.perform(get("/api/notifications/user/" + recipient.getId() + "?size=100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()", is(25)))
                .andExpect(jsonPath("$.content[24].title", is("Aviso 0")));
    }

    @Test
    @WithMockUser(roles = "CITIZEN")
    void shouldPageOnlyUnreadNotifications() throws Exception {
        User recipient = saveUser();
        for (int index = 0; index < 5; index++) {
            saveNotification(recipient, "Aviso " + index, BASE_TIME.plusMinutes(index), index < 2);
        }

        mockMvc.perform(get("/api/notifications/user/" + recipient.getId() + "?unreadOnly=true&size=2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(3)))
                .andExpect(jsonPath("$.content[0].title", is("Aviso 4")))
                .andExpect(jsonPath("$.content[1].title", is("Aviso 3")));
    }

    @Test
    @WithMockUser(roles = "CITIZEN")
    void shouldRejectNotificationPageLargerThanTheMaximum() throws Exception {
        mockMvc.perform(get("/api/notifications/user/" + UUID.randomUUID() + "?size=500"))
                .andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- GECOR historic map

    @Test
    void shouldServeTheWholeHistoricDatasetUnderTheCapByDefault() throws Exception {
        mockMvc.perform(get("/api/opendata/incidents"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.truncated", is(false)))
                .andExpect(jsonPath("$.totalAvailable", greaterThan(0)));
    }

    @Test
    void shouldTruncateTheHistoricMapAndReportTheTotal() throws Exception {
        JsonNode body = getJson("/api/opendata/incidents?limit=10");

        assertThat(body.get("incidents")).hasSize(10);
        assertThat(body.get("truncated").asBoolean()).isTrue();
        assertThat(body.get("totalAvailable").asInt()).isGreaterThan(10);
        // Stable: the same first point on every request.
        assertThat(getJson("/api/opendata/incidents?limit=1").get("incidents").get(0).get("id").asText())
                .isEqualTo(body.get("incidents").get(0).get("id").asText());
    }

    @Test
    void shouldRejectHistoricLimitOutOfRange() throws Exception {
        mockMvc.perform(get("/api/opendata/incidents?limit=0")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/opendata/incidents?limit=5001"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("5000")));
    }

    // ---------------------------------------------------------------- helpers

    private JsonNode getJson(String url) throws Exception {
        String content = mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(content);
    }

    private Incident saveIncident(String category, LocalDateTime createdAt) {
        Incident incident = new Incident();
        incident.setTitle("Incidencia de paginación");
        incident.setDescription("Creada por PaginationContractTest");
        incident.setCategory(category);
        incident.setLatitude(36.7213);
        incident.setLongitude(-4.4214);
        incident.setStatus(IncidentStatus.VALIDATED);
        incident.setCreatedAt(createdAt);
        return incidentRepository.save(incident);
    }

    private void saveAssignment(UUID incidentId, String department, LocalDateTime assignedAt) {
        Assignment assignment = new Assignment();
        assignment.setIncidentId(incidentId);
        assignment.setDepartment(department);
        assignment.setStatus(AssignmentStatus.CANCELLED);
        assignment.setAssignedAt(assignedAt);
        assignmentRepository.save(assignment);
    }

    private User saveUser() {
        User user = new User();
        user.setName("Vecina Paginada");
        user.setEmail("pagination." + UUID.randomUUID() + "@urbanpulse.test");
        user.setRole(Role.CITIZEN);
        return userRepository.save(user);
    }

    private void saveNotification(User recipient, String title, LocalDateTime createdAt, boolean read) {
        Notification notification = new Notification();
        notification.setRecipient(recipient);
        notification.setTitle(title);
        notification.setMessage("Mensaje de prueba");
        notification.setType(Notification.NotificationType.SYSTEM_ALERT);
        notification.setCreatedAt(createdAt);
        notification.setRead(read);
        notificationRepository.save(notification);
    }
}

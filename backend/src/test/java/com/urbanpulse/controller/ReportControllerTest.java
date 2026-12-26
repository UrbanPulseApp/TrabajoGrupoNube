package com.urbanpulse.controller;

import com.jayway.jsonpath.JsonPath;
import com.urbanpulse.entity.Incident;
import com.urbanpulse.entity.Report;
import com.urbanpulse.entity.User;
import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.enums.ReportLinkType;
import com.urbanpulse.enums.Role;
import com.urbanpulse.repository.IncidentRepository;
import com.urbanpulse.repository.StatusChangeRepository;
import com.urbanpulse.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import javax.persistence.EntityManager;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Registering a report and joining an existing incident (issue #117, ADR-25 and ADR-26).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ReportControllerTest {

    private static final double LATITUDE = 36.7185;
    private static final double LONGITUDE = -4.4205;
    // About 11 m and 56 m to the north.
    private static final double NEARBY_LATITUDE = LATITUDE + 0.0001;
    private static final double FAR_LATITUDE = LATITUDE + 0.0005;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private IncidentRepository incidentRepository;

    @Autowired
    private StatusChangeRepository statusChangeRepository;

    @Autowired
    private EntityManager entityManager;

    // ---------------------------------------------------------------- new incident

    @Test
    void shouldCreateAnIncidentWithTheReportWhenNoTargetIsChosen() throws Exception {
        User citizen = createUser(Role.CITIZEN);

        String body = submit(citizen, reportJson("Bache en la Alameda", "STREET", LATITUDE, null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reportId").exists())
                .andExpect(jsonPath("$.linkType", is("ORIGINAL")))
                .andExpect(jsonPath("$.description", is("Hay un bache hondo")))
                .andExpect(jsonPath("$.category", is("STREET")))
                .andExpect(jsonPath("$.location.latitude", is(LATITUDE)))
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(jsonPath("$.reporterId").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        Incident incident = reload(UUID.fromString(JsonPath.read(body, "$.incidentId")));
        assertThat(incident.getTitle()).isEqualTo("Bache en la Alameda");
        assertThat(incident.getStatus()).isEqualTo(IncidentStatus.REPORTED);
        assertThat(incident.getReportCount()).isEqualTo(1);
        assertThat(incident.getReports()).extracting(Report::getReporterId).containsExactly(citizen.getId());
        assertThat(statusChangeRepository.findByIncidentIdOrderByChangedAtAsc(incident.getId())).hasSize(1);
    }

    @Test
    void shouldRequireATitleWhenTheReportCreatesAnIncident() throws Exception {
        submit(createUser(Role.CITIZEN), reportJson(" ", "STREET", LATITUDE, null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("VALIDATION_ERROR")))
                .andExpect(jsonPath("$.errors.length()", is(1)))
                .andExpect(jsonPath("$.errors[0].field", is("title")))
                .andExpect(jsonPath("$.errors[0].message", is("El título es obligatorio")));
    }

    @Test
    void shouldValidateTheReportedData() throws Exception {
        submit(createUser(Role.CITIZEN), "{\"title\": \"Bache\", \"description\": \"\", \"latitude\": 95, \"longitude\": 0}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors[?(@.field == 'description')]").exists())
                .andExpect(jsonPath("$.errors[?(@.field == 'latitude')]").exists());
    }

    // ---------------------------------------------------------------- joining an incident

    @Test
    void shouldAddTheReportToTheChosenIncidentWithoutCreatingAnother() throws Exception {
        UUID targetId = createIncident(createUser(Role.CITIZEN), "STREET", IncidentStatus.VALIDATED);
        User neighbour = createUser(Role.CITIZEN);
        long incidentsBefore = incidentRepository.count();

        // Without title: the incident already has one.
        submit(neighbour, reportJson(null, "STREET", NEARBY_LATITUDE, targetId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reportId").exists())
                .andExpect(jsonPath("$.incidentId", is(targetId.toString())))
                .andExpect(jsonPath("$.linkType", is("CITIZEN_CONFIRMED")));

        assertThat(incidentRepository.count()).isEqualTo(incidentsBefore);
        Incident incident = reload(targetId);
        assertThat(incident.getReportCount()).isEqualTo(2);
        assertThat(incident.getStatus()).isEqualTo(IncidentStatus.VALIDATED);
        assertThat(incident.getDescription()).isEqualTo("Descripción original");
        assertThat(incident.getLatitude()).isEqualTo(LATITUDE);
        assertThat(incident.getReports())
                .filteredOn(report -> report.getLinkType() == ReportLinkType.CITIZEN_CONFIRMED)
                .singleElement()
                .satisfies(report -> {
                    assertThat(report.getReporterId()).isEqualTo(neighbour.getId());
                    assertThat(report.getDescription()).isEqualTo("Hay un bache hondo");
                    assertThat(report.getLatitude()).isEqualTo(NEARBY_LATITUDE);
                });
        mockMvc.perform(get("/api/incidents/" + targetId)).andExpect(jsonPath("$.reportCount", is(2)));
    }

    @Test
    void shouldAcceptAnotherReportOfTheSameCitizenWithoutCountingThemTwice() throws Exception {
        User citizen = createUser(Role.CITIZEN);
        UUID targetId = createIncident(citizen, "STREET", IncidentStatus.REPORTED);

        submit(citizen, reportJson(null, "STREET", LATITUDE, targetId)).andExpect(status().isCreated());

        Incident incident = reload(targetId);
        assertThat(incident.getReports()).hasSize(2);
        assertThat(incident.getReportCount()).isEqualTo(1);
    }

    @Test
    void shouldAllowJoiningAReopenedIncident() throws Exception {
        UUID targetId = createIncident(createUser(Role.CITIZEN), "STREET", IncidentStatus.REOPENED);

        submit(createUser(Role.CITIZEN), reportJson(null, "STREET", LATITUDE, targetId))
                .andExpect(status().isCreated());
    }

    @ParameterizedTest
    @EnumSource(value = IncidentStatus.class, names = {"RESOLVED", "CLOSED", "REJECTED"})
    void shouldRejectJoiningAnIncidentThatIsNoLongerActive(IncidentStatus status) throws Exception {
        UUID targetId = createIncident(createUser(Role.CITIZEN), "STREET", status);

        submit(createUser(Role.CITIZEN), reportJson(null, "STREET", LATITUDE, targetId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("REPORT_TARGET_NOT_ELIGIBLE")))
                .andExpect(jsonPath("$.requestId").exists());

        assertThat(reload(targetId).getReportCount()).isEqualTo(1);
    }

    @Test
    void shouldRejectJoiningAnIncidentOutsideTheRadiusOrOfAnotherCategory() throws Exception {
        UUID targetId = createIncident(createUser(Role.CITIZEN), "STREET", IncidentStatus.REPORTED);
        User citizen = createUser(Role.CITIZEN);

        submit(citizen, reportJson(null, "STREET", FAR_LATITUDE, targetId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("REPORT_TARGET_NOT_ELIGIBLE")));
        submit(citizen, reportJson(null, "LIGHTING", LATITUDE, targetId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("REPORT_TARGET_NOT_ELIGIBLE")));

        assertThat(reload(targetId).getReports()).hasSize(1);
    }

    @Test
    void shouldReturnNotFoundWhenTheChosenIncidentDoesNotExist() throws Exception {
        submit(createUser(Role.CITIZEN), reportJson(null, "STREET", LATITUDE, UUID.randomUUID()))
                .andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------- candidates shown in the form

    @Test
    void shouldOfferReopenedIncidentsAsCandidates() throws Exception {
        String category = "REOPENED-" + UUID.randomUUID();
        UUID incidentId = createIncident(createUser(Role.CITIZEN), category, IncidentStatus.REOPENED);

        mockMvc.perform(get("/api/incidents/duplicates")
                        .param("latitude", String.valueOf(LATITUDE))
                        .param("longitude", String.valueOf(LONGITUDE))
                        .param("category", category))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id", is(incidentId.toString())));
    }

    @Test
    void shouldSearchCandidatesWithinTheConfiguredRadiusByDefault() throws Exception {
        String category = "RADIUS-" + UUID.randomUUID();
        createIncident(createUser(Role.CITIZEN), category, IncidentStatus.REPORTED);

        mockMvc.perform(get("/api/incidents/duplicates")
                        .param("latitude", String.valueOf(FAR_LATITUDE))
                        .param("longitude", String.valueOf(LONGITUDE))
                        .param("category", category))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", empty()));
        // Other screens can still look further away.
        mockMvc.perform(get("/api/incidents/duplicates")
                        .param("latitude", String.valueOf(FAR_LATITUDE))
                        .param("longitude", String.valueOf(LONGITUDE))
                        .param("category", category)
                        .param("radiusMeters", "300"))
                .andExpect(jsonPath("$.length()", is(1)));
    }

    // ---------------------------------------------------------------- permissions

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"CITIZEN", "OPERATOR", "ADMIN"})
    void shouldAllowReportingToCitizensOperatorsAndAdmins(Role role) throws Exception {
        submit(createUser(role), reportJson("Bache", "STREET", LATITUDE, null)).andExpect(status().isCreated());
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"TECHNICIAN", "ANALYST", "AUDITOR"})
    void shouldForbidReportingToTheOtherRoles(Role role) throws Exception {
        submit(createUser(role), reportJson("Bache", "STREET", LATITUDE, null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("FORBIDDEN")));
    }

    @Test
    void shouldRequireASessionToReport() throws Exception {
        mockMvc.perform(post("/api/reports").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reportJson("Bache", "STREET", LATITUDE, null)))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions submit(User author, String json) throws Exception {
        return mockMvc.perform(post("/api/reports")
                .with(user(author.getEmail()).roles(author.getRole().name()))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private String reportJson(String title, String category, double latitude, UUID targetIncidentId) {
        return "{"
                + (title == null ? "" : "\"title\": \"" + title + "\", ")
                + (targetIncidentId == null ? "" : "\"targetIncidentId\": \"" + targetIncidentId + "\", ")
                + "\"description\": \"Hay un bache hondo\", "
                + "\"category\": \"" + category + "\", "
                + "\"latitude\": " + latitude + ", \"longitude\": " + LONGITUDE + "}";
    }

    private UUID createIncident(User reporter, String category, IncidentStatus status) {
        Incident incident = new Incident();
        incident.setTitle("Bache original");
        incident.setDescription("Descripción original");
        incident.setCategory(category);
        incident.setLatitude(LATITUDE);
        incident.setLongitude(LONGITUDE);
        incident.setStatus(status);
        incident.addOriginalReport(reporter.getId());
        UUID id = incidentRepository.saveAndFlush(incident).getId();
        entityManager.clear();
        return id;
    }

    // Reads the incident from the database instead of the persistence context shared with the request.
    private Incident reload(UUID incidentId) {
        entityManager.flush();
        entityManager.clear();
        return entityManager.find(Incident.class, incidentId);
    }

    private User createUser(Role role) {
        User user = new User();
        user.setName("Persona que avisa");
        user.setEmail("report." + UUID.randomUUID() + "@urbanpulse.test");
        user.setRole(role);
        user.setActive(true);
        return userRepository.save(user);
    }
}

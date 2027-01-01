package com.urbanpulse.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanpulse.entity.Assignment;
import com.urbanpulse.entity.Incident;
import com.urbanpulse.entity.StatusChange;
import com.urbanpulse.entity.UrbanContext;
import com.urbanpulse.entity.User;
import com.urbanpulse.enums.AssignmentStatus;
import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.enums.Role;
import com.urbanpulse.repository.AssignmentRepository;
import com.urbanpulse.repository.IncidentRepository;
import com.urbanpulse.repository.StatusChangeRepository;
import com.urbanpulse.repository.UrbanContextRepository;
import com.urbanpulse.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Indicators of the municipal panel (D-F1-02, ADR-23). Every incident of a test has a category that
 * starts with the same unique prefix, so the sample data never interferes.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class DashboardControllerTest {

    private static final String SUMMARY = "/api/dashboard/summary";
    private static final LocalDateTime JANUARY = LocalDateTime.of(2026, 1, 10, 8, 0);
    private static final LocalDateTime FEBRUARY = LocalDateTime.of(2026, 2, 10, 8, 0);

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private IncidentRepository incidentRepository;
    @Autowired
    private StatusChangeRepository statusChangeRepository;
    @Autowired
    private UrbanContextRepository urbanContextRepository;
    @Autowired
    private AssignmentRepository assignmentRepository;
    @Autowired
    private UserRepository userRepository;

    private final String category = "PANEL-" + UUID.randomUUID();
    private User operator;
    private User technician;

    @BeforeEach
    void createStaff() {
        operator = createUser(Role.OPERATOR);
        technician = createUser(Role.TECHNICIAN);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"OPERATOR", "TECHNICIAN", "ADMIN"})
    void shouldAllowTheMunicipalStaff(Role role) throws Exception {
        mockMvc.perform(get(SUMMARY).with(as(createUser(role)))).andExpect(status().isOk());
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"CITIZEN", "ANALYST", "AUDITOR"})
    void shouldForbidTheOtherRoles(Role role) throws Exception {
        mockMvc.perform(get(SUMMARY).with(as(createUser(role))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("FORBIDDEN")));
    }

    @Test
    void shouldAskForLogin() throws Exception {
        mockMvc.perform(get(SUMMARY)).andExpect(status().isUnauthorized());
    }

    @Test
    void shouldRejectInvalidFilters() throws Exception {
        mockMvc.perform(get(SUMMARY).param("status", "NOT_A_STATUS").with(as(operator)))
                .andExpect(status().isBadRequest());
    }

    /** The reason of this endpoint: the operator sees the same numbers in the three areas of the panel. */
    @ParameterizedTest
    @ValueSource(strings = {
            "", "status=REPORTED,VALIDATED", "status=RESOLVED", "district=Distrito Centro", "district=NONE",
            "q=farola", "minReports=2", "from=2026-02-01T00:00:00", "to=2026-01-31T23:59:59",
            "assignedToMe=true", "assignedToMe=true&status=ASSIGNED&district=Distrito Centro"
    })
    void shouldMatchTheListForTheSameFilters(String filters) throws Exception {
        createVariedIncidents();

        JsonNode summary = getJson(SUMMARY, filters, technician);
        JsonNode list = getJson("/api/incidents", filters + "&size=100", technician);
        JsonNode map = getJson("/api/incidents/map",
                filters + "&minLatitude=36&maxLatitude=37&minLongitude=-5&maxLongitude=-4", technician);

        long total = summary.get("total").asLong();
        assertThat(total).isPositive()
                .isEqualTo(list.get("totalElements").asLong())
                .isEqualTo(map.get("totalInBounds").asLong());
        for (IncidentStatus status : IncidentStatus.values()) {
            long listed = 0;
            for (JsonNode incident : list.get("content")) {
                listed += incident.get("status").asText().equals(status.name()) ? 1 : 0;
            }
            assertThat(summary.at("/byStatus/" + status.name()).asLong()).as(status.name()).isEqualTo(listed);
        }
        assertThat(sum(summary.get("byCategory"))).isEqualTo(total);
        assertThat(sum(summary.get("byDistrict"))).isEqualTo(total);
    }

    @Test
    void shouldCountActiveIncidentsAndGroupThemByCategoryAndDistrict() throws Exception {
        inDistrict(incident(IncidentStatus.REPORTED, JANUARY), "Distrito Centro");
        inDistrict(incident(IncidentStatus.VALIDATED, JANUARY), "Distrito Centro");
        inDistrict(incident(IncidentStatus.CLOSED, JANUARY), null);
        incident(IncidentStatus.REOPENED, JANUARY);

        mockMvc.perform(get(SUMMARY).param("category", category).with(as(operator)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total", is(4)))
                .andExpect(jsonPath("$.active", is(3)))
                .andExpect(jsonPath("$.byStatus.ASSIGNED", is(0)))
                .andExpect(jsonPath("$.byCategory[0].name", is(category)))
                .andExpect(jsonPath("$.byCategory[0].count", is(4)))
                .andExpect(jsonPath("$.byDistrict[*].count", contains(2, 2)))
                // Incidents without a known district are not hidden: they come last with a null name.
                .andExpect(jsonPath("$.byDistrict[0].name", is("Distrito Centro")))
                .andExpect(jsonPath("$.byDistrict[1].name").value((Object) null));
    }

    /** Their reports already count in the incident that absorbed them (ADR-27). */
    @Test
    void shouldLeaveOutTheMergedIncidentsUnlessAskedFor() throws Exception {
        incident(IncidentStatus.VALIDATED, JANUARY);
        change(incident(IncidentStatus.MERGED, JANUARY), IncidentStatus.VALIDATED, JANUARY.plusHours(2));

        JsonNode summary = getJson(SUMMARY, "", operator);
        assertThat(summary.get("total").asLong()).isEqualTo(1);
        assertThat(summary.get("active").asLong()).isEqualTo(1);
        assertThat(summary.get("created").asLong()).isEqualTo(1);
        assertThat(summary.at("/byStatus/MERGED").asLong()).isZero();
        assertThat(sum(summary.get("byCategory"))).isEqualTo(1);
        assertThat(summary.get("averageHoursToValidation").isNull()).isTrue();
        assertThat(getJson(SUMMARY, "status=MERGED", operator).get("total").asLong()).isEqualTo(1);
    }

    @Test
    void shouldMeasureCreationsResolutionsAndAverageTimes() throws Exception {
        Incident first = incident(IncidentStatus.CLOSED, JANUARY);
        change(first, IncidentStatus.VALIDATED, JANUARY.plusHours(2));
        change(first, IncidentStatus.RESOLVED, JANUARY.plusHours(10));
        Incident second = incident(IncidentStatus.RESOLVED, JANUARY);
        change(second, IncidentStatus.VALIDATED, JANUARY.plusHours(4));
        // Back to VALIDATED after cancelling its assignment: only the first validation counts.
        change(second, IncidentStatus.VALIDATED, JANUARY.plusHours(8));
        change(second, IncidentStatus.RESOLVED, JANUARY.plusHours(20));
        // Reopened and resolved again: only the first resolution counts.
        change(second, IncidentStatus.RESOLVED, JANUARY.plusHours(100));
        incident(IncidentStatus.REPORTED, JANUARY);

        mockMvc.perform(get(SUMMARY).param("category", category).with(as(operator)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created", is(3)))
                .andExpect(jsonPath("$.resolved", is(2)))
                .andExpect(jsonPath("$.averageHoursToValidation", is(3.0)))
                .andExpect(jsonPath("$.averageHoursToResolution", is(15.0)));
    }

    @Test
    void shouldPlaceEachResolutionInThePeriodInWhichItHappened() throws Exception {
        Incident resolvedInFebruary = incident(IncidentStatus.RESOLVED, JANUARY);
        change(resolvedInFebruary, IncidentStatus.RESOLVED, FEBRUARY);
        incident(IncidentStatus.REPORTED, FEBRUARY);

        // The status filter (active incidents by default in the panel) does not hide the resolved work.
        mockMvc.perform(get(SUMMARY).param("category", category).param("status", "REPORTED")
                        .param("from", "2026-02-01T00:00:00").param("to", "2026-02-28T23:59:59").with(as(operator)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total", is(1)))
                .andExpect(jsonPath("$.created", is(1)))
                .andExpect(jsonPath("$.resolved", is(1)));
        mockMvc.perform(get(SUMMARY).param("category", category)
                        .param("to", "2026-01-31T23:59:59").with(as(operator)))
                .andExpect(jsonPath("$.created", is(1)))
                .andExpect(jsonPath("$.resolved", is(0)))
                .andExpect(jsonPath("$.averageHoursToResolution").value((Object) null));
    }

    @Test
    void shouldListTheIncidentsReportedByMorePeople() throws Exception {
        incident(IncidentStatus.REPORTED, JANUARY);
        Incident two = incident(IncidentStatus.REPORTED, JANUARY);
        addReports(two, 1);
        Incident four = incident(IncidentStatus.REPORTED, JANUARY);
        addReports(four, 3);

        mockMvc.perform(get(SUMMARY).param("category", category).with(as(operator)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mostReported[*].id",
                        contains(four.getId().toString(), two.getId().toString())))
                .andExpect(jsonPath("$.mostReported[0].reportCount", is(4)))
                .andExpect(jsonPath("$.mostReported[0].title", is(four.getTitle())));
    }

    @Test
    void shouldShowTheTechnicianOnlyTheirOwnAssignments() throws Exception {
        User colleague = createUser(Role.TECHNICIAN);
        assign(incident(IncidentStatus.ASSIGNED, JANUARY), technician, AssignmentStatus.ACTIVE);
        Incident finished = incident(IncidentStatus.RESOLVED, JANUARY);
        change(finished, IncidentStatus.RESOLVED, FEBRUARY);
        assign(finished, technician, AssignmentStatus.COMPLETED);
        assign(incident(IncidentStatus.ASSIGNED, JANUARY), colleague, AssignmentStatus.ACTIVE);

        // The default filters of the technician do not hide the work already finished.
        mockMvc.perform(get(SUMMARY).param("category", category).param("assignedToMe", "true")
                        .param("status", "ASSIGNED").with(as(technician)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total", is(1)))
                .andExpect(jsonPath("$.resolved", is(1)))
                .andExpect(jsonPath("$.myAssignments.ACTIVE", is(1)))
                .andExpect(jsonPath("$.myAssignments.COMPLETED", is(1)))
                .andExpect(jsonPath("$.myAssignments.CANCELLED", is(0)));
        mockMvc.perform(get(SUMMARY).param("category", category).with(as(operator)))
                .andExpect(jsonPath("$.total", is(3)))
                .andExpect(jsonPath("$.myAssignments").value((Object) null));
    }

    private void createVariedIncidents() {
        Incident first = inDistrict(incident(IncidentStatus.REPORTED, JANUARY), "Distrito Centro");
        first.setTitle("Farola apagada");
        addReports(first, 2);
        inDistrict(incident(IncidentStatus.VALIDATED, FEBRUARY), "Teatinos-Universidad");
        assign(inDistrict(incident(IncidentStatus.ASSIGNED, FEBRUARY), "Distrito Centro"), technician,
                AssignmentStatus.ACTIVE);
        assign(incident(IncidentStatus.IN_PROGRESS, JANUARY), technician, AssignmentStatus.ACTIVE);
        incident(IncidentStatus.RESOLVED, FEBRUARY);
        Incident withoutCategoryMatch = incident(IncidentStatus.REPORTED, FEBRUARY);
        withoutCategoryMatch.setCategory(category + "-B");
        incidentRepository.flush();
    }

    private JsonNode getJson(String path, String filters, User account) throws Exception {
        String uri = UriComponentsBuilder.fromPath(path).query(filters)
                .queryParam("category", category, category + "-B").build().encode().toUriString();
        return objectMapper.readTree(mockMvc.perform(get(URI.create(uri)).with(as(account)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray());
    }

    private long sum(JsonNode groups) {
        long sum = 0;
        for (JsonNode group : groups) {
            sum += group.get("count").asLong();
        }
        return sum;
    }

    private RequestPostProcessor as(User account) {
        return user(account.getEmail()).roles(account.getRole().name());
    }

    private Incident incident(IncidentStatus status, LocalDateTime createdAt) {
        Incident incident = new Incident();
        incident.setTitle("Bache en la calzada");
        incident.setDescription("Bache hondo en el carril bus");
        incident.setCategory(category);
        incident.setLatitude(36.72);
        incident.setLongitude(-4.42);
        incident.setStatus(status);
        incident.setCreatedAt(createdAt);
        incident.addOriginalReport(null);
        return incidentRepository.saveAndFlush(incident);
    }

    private void addReports(Incident incident, int people) {
        for (int i = 0; i < people; i++) {
            incident.addConfirmedReport(UUID.randomUUID(), "Yo también lo he visto", category, 36.72, -4.42,
                    LocalDateTime.now());
        }
        incidentRepository.flush();
    }

    private void change(Incident incident, IncidentStatus newStatus, LocalDateTime changedAt) {
        StatusChange change = new StatusChange();
        change.setIncidentId(incident.getId());
        change.setNewStatus(newStatus);
        change.setChangedAt(changedAt);
        statusChangeRepository.saveAndFlush(change);
    }

    private Incident inDistrict(Incident incident, String district) {
        UrbanContext context = UrbanContext.unavailable(incident.getId());
        context.setDistrict(district);
        urbanContextRepository.saveAndFlush(context);
        return incident;
    }

    private void assign(Incident incident, User account, AssignmentStatus status) {
        Assignment assignment = new Assignment();
        assignment.setIncidentId(incident.getId());
        assignment.setDepartment("Movilidad");
        assignment.setTechnicianId(account.getId());
        assignment.setStatus(status);
        assignment.setAssignedAt(LocalDateTime.now());
        assignmentRepository.saveAndFlush(assignment);
    }

    private User createUser(Role role) {
        User account = new User();
        account.setName("Cuenta de prueba");
        account.setEmail(role.name().toLowerCase() + "." + UUID.randomUUID() + "@urbanpulse.test");
        account.setRole(role);
        account.setActive(true);
        return userRepository.saveAndFlush(account);
    }
}

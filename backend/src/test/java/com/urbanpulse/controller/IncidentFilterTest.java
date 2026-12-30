package com.urbanpulse.controller;

import com.urbanpulse.entity.Assignment;
import com.urbanpulse.entity.Incident;
import com.urbanpulse.entity.UrbanContext;
import com.urbanpulse.entity.User;
import com.urbanpulse.enums.AssignmentStatus;
import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.enums.Role;
import com.urbanpulse.repository.AssignmentRepository;
import com.urbanpulse.repository.IncidentRepository;
import com.urbanpulse.repository.UrbanContextRepository;
import com.urbanpulse.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.UUID;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Common filters of the list and the map (D-F1-02, ADR-23): both must select the same incidents.
 * Each test uses its own category, so the sample data never interferes.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class IncidentFilterTest {

    private static final String LIST = "/api/incidents";
    private static final String MAP = "/api/incidents/map";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private IncidentRepository incidentRepository;
    @Autowired
    private UrbanContextRepository urbanContextRepository;
    @Autowired
    private AssignmentRepository assignmentRepository;
    @Autowired
    private UserRepository userRepository;

    private final String category = "FILTER-" + UUID.randomUUID();

    @ParameterizedTest
    @ValueSource(strings = {LIST, MAP})
    void shouldFilterBySeveralStatuses(String path) throws Exception {
        Incident reported = incident(IncidentStatus.REPORTED);
        Incident reopened = incident(IncidentStatus.REOPENED);
        incident(IncidentStatus.CLOSED);

        expectOnly(path, request(path).param("status", "REPORTED", "REOPENED"), reported, reopened);
        // The same parameter also accepts comma-separated values.
        expectOnly(path, request(path).param("status", "REPORTED,REOPENED"), reported, reopened);
    }

    @ParameterizedTest
    @ValueSource(strings = {LIST, MAP})
    void shouldFilterBySeveralCategoriesIgnoringCase(String path) throws Exception {
        Incident first = incident(IncidentStatus.REPORTED);
        Incident second = incident(IncidentStatus.REPORTED);
        second.setCategory(category + "-B");
        Incident third = incident(IncidentStatus.REPORTED);
        third.setCategory(category + "-C");
        incidentRepository.flush();

        expectOnly(path, area(path).param("category", category.toLowerCase(), category + "-b"), first, second);
    }

    @ParameterizedTest
    @ValueSource(strings = {LIST, MAP})
    void shouldFilterByDistrict(String path) throws Exception {
        Incident centro = inDistrict(incident(IncidentStatus.REPORTED), "Distrito Centro");
        inDistrict(incident(IncidentStatus.REPORTED), "Teatinos-Universidad");

        expectOnly(path, request(path).param("district", "distrito centro"), centro);
    }

    @ParameterizedTest
    @ValueSource(strings = {LIST, MAP})
    void shouldFilterIncidentsWithoutDistrict(String path) throws Exception {
        Incident withoutContext = incident(IncidentStatus.REPORTED);
        Incident unavailable = inDistrict(incident(IncidentStatus.REPORTED), null);
        inDistrict(incident(IncidentStatus.REPORTED), "Distrito Centro");

        expectOnly(path, request(path).param("district", "NONE"), withoutContext, unavailable);
    }

    @ParameterizedTest
    @ValueSource(strings = {LIST, MAP})
    void shouldFilterByMinimumReports(String path) throws Exception {
        incident(IncidentStatus.REPORTED);
        Incident popular = incident(IncidentStatus.REPORTED);
        popular.addConfirmedReport(UUID.randomUUID(), "Yo también lo he visto", category, 36.72, -4.42,
                LocalDateTime.now());
        incidentRepository.flush();

        expectOnly(path, request(path).param("minReports", "2"), popular);
    }

    @ParameterizedTest
    @ValueSource(strings = {LIST, MAP})
    void shouldFilterByTextAndDates(String path) throws Exception {
        Incident old = incident(IncidentStatus.REPORTED);
        old.setTitle("Farola antigua");
        old.setCreatedAt(LocalDateTime.of(2026, 1, 10, 12, 0));
        Incident recent = incident(IncidentStatus.REPORTED);
        recent.setTitle("Farola reciente");
        recent.setCreatedAt(LocalDateTime.of(2026, 2, 10, 12, 0));
        Incident other = incident(IncidentStatus.REPORTED);
        other.setCreatedAt(LocalDateTime.of(2026, 2, 10, 12, 0));
        incidentRepository.flush();

        expectOnly(path, request(path).param("q", "FAROLA")
                .param("from", "2026-02-01T00:00:00").param("to", "2026-02-28T23:59:59"), recent);
    }

    @ParameterizedTest
    @ValueSource(strings = {LIST, MAP})
    void shouldReturnOnlyTheIncidentsAssignedToTheTechnicianOfTheSession(String path) throws Exception {
        User technician = createUser(Role.TECHNICIAN);
        User colleague = createUser(Role.TECHNICIAN);
        Incident mine = incident(IncidentStatus.ASSIGNED);
        assign(mine, technician, AssignmentStatus.ACTIVE);
        assign(incident(IncidentStatus.ASSIGNED), colleague, AssignmentStatus.ACTIVE);
        assign(incident(IncidentStatus.VALIDATED), technician, AssignmentStatus.CANCELLED);
        incident(IncidentStatus.REPORTED);

        // An identifier sent by the client is ignored: only the session decides whose incidents they are.
        expectOnly(path, request(path).param("assignedToMe", "true")
                .param("technicianId", colleague.getId().toString())
                .with(user(technician.getEmail()).roles("TECHNICIAN")), mine);
    }

    @ParameterizedTest
    @ValueSource(strings = {LIST, MAP})
    void shouldAskForLoginToFilterByAssignedToMe(String path) throws Exception {
        mockMvc.perform(request(path).param("assignedToMe", "true"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code", is("UNAUTHENTICATED")));
    }

    @ParameterizedTest
    @CsvSource({"CITIZEN", "ANALYST", "AUDITOR"})
    void shouldForbidAssignedToMeToRolesOutsideTheMunicipalStaff(Role role) throws Exception {
        User account = createUser(role);

        for (String path : new String[]{LIST, MAP}) {
            mockMvc.perform(request(path).param("assignedToMe", "true")
                            .with(user(account.getEmail()).roles(role.name())))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code", is("FORBIDDEN")));
        }
    }

    @Test
    void shouldIgnoreEmptyFiltersAndKeepTheListPublic() throws Exception {
        Incident incident = incident(IncidentStatus.CLOSED);

        expectOnly(LIST, request(LIST).param("status", "").param("district", "").param("q", "")
                .param("from", "").param("minReports", "").param("assignedToMe", "false"), incident);
    }

    @ParameterizedTest
    @CsvSource({
            "status, NOT_A_STATUS", "from, yesterday", "minReports, many", "minReports, 0", "assignedToMe, maybe"
    })
    void shouldRejectInvalidFilters(String name, String value) throws Exception {
        for (String path : new String[]{LIST, MAP}) {
            mockMvc.perform(request(path).param(name, value))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code", is("BAD_REQUEST")));
        }
    }

    @Test
    void shouldRejectAnInvertedDateRange() throws Exception {
        mockMvc.perform(request(MAP).param("from", "2026-02-02T00:00:00").param("to", "2026-02-01T00:00:00"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldReturnTheMinimumDataToPaintTheMap() throws Exception {
        Incident incident = incident(IncidentStatus.VALIDATED);

        mockMvc.perform(request(MAP))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalInBounds", is(1)))
                .andExpect(jsonPath("$.truncated", is(false)))
                .andExpect(jsonPath("$.items[0].id", is(incident.getId().toString())))
                .andExpect(jsonPath("$.items[0].title", is(incident.getTitle())))
                .andExpect(jsonPath("$.items[0].status", is("VALIDATED")))
                .andExpect(jsonPath("$.items[0].reportCount", is(1)))
                .andExpect(jsonPath("$.items[0].description").doesNotExist());
    }

    @Test
    void shouldReturnTheNewestIncidentsAndWarnWhenTheMapIsTruncated() throws Exception {
        Incident oldest = incident(IncidentStatus.REPORTED);
        oldest.setCreatedAt(LocalDateTime.of(2026, 3, 1, 9, 0));
        Incident middle = incident(IncidentStatus.REPORTED);
        middle.setCreatedAt(LocalDateTime.of(2026, 3, 2, 9, 0));
        Incident newest = incident(IncidentStatus.REPORTED);
        newest.setCreatedAt(LocalDateTime.of(2026, 3, 3, 9, 0));
        incidentRepository.flush();

        expectOnly(MAP, request(MAP).param("limit", "2"), newest, middle);
        mockMvc.perform(request(MAP).param("limit", "2"))
                .andExpect(jsonPath("$.items[0].id", is(newest.getId().toString())))
                .andExpect(jsonPath("$.totalInBounds", is(3)))
                .andExpect(jsonPath("$.truncated", is(true)));
        mockMvc.perform(request(MAP).param("limit", "3"))
                .andExpect(jsonPath("$.totalInBounds", is(3)))
                .andExpect(jsonPath("$.truncated", is(false)));
    }

    @Test
    void shouldOnlyReturnTheVisibleArea() throws Exception {
        Incident incident = incident(IncidentStatus.REPORTED);
        incident.setLatitude(36.80);
        incidentRepository.flush();

        mockMvc.perform(request(MAP))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", empty()))
                .andExpect(jsonPath("$.totalInBounds", is(0)));
    }

    private MockHttpServletRequestBuilder request(String path) {
        return area(path).param("category", category);
    }

    private MockHttpServletRequestBuilder area(String path) {
        MockHttpServletRequestBuilder request = get(path);
        return MAP.equals(path)
                ? request.param("minLatitude", "36.70").param("maxLatitude", "36.75")
                        .param("minLongitude", "-4.45").param("maxLongitude", "-4.40")
                : request;
    }

    private void expectOnly(String path, MockHttpServletRequestBuilder request, Incident... expected)
            throws Exception {
        String[] ids = Arrays.stream(expected).map(item -> item.getId().toString()).toArray(String[]::new);
        mockMvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath((MAP.equals(path) ? "$.items" : "$.content") + "[*].id",
                        containsInAnyOrder(ids)));
    }

    private Incident incident(IncidentStatus status) {
        Incident incident = new Incident();
        incident.setTitle("Bache en la calzada");
        incident.setDescription("Bache hondo en el carril bus");
        incident.setCategory(category);
        incident.setLatitude(36.72);
        incident.setLongitude(-4.42);
        incident.setStatus(status);
        incident.setCreatedAt(LocalDateTime.now());
        incident.addOriginalReport(null);
        return incidentRepository.saveAndFlush(incident);
    }

    private Incident inDistrict(Incident incident, String district) {
        UrbanContext context = UrbanContext.unavailable(incident.getId());
        context.setDistrict(district);
        urbanContextRepository.saveAndFlush(context);
        return incident;
    }

    private void assign(Incident incident, User technician, AssignmentStatus status) {
        Assignment assignment = new Assignment();
        assignment.setIncidentId(incident.getId());
        assignment.setDepartment("Movilidad");
        assignment.setTechnicianId(technician.getId());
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

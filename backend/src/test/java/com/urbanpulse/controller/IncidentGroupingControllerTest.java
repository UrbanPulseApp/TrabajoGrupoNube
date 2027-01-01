package com.urbanpulse.controller;

import com.jayway.jsonpath.JsonPath;
import com.urbanpulse.entity.Attachment;
import com.urbanpulse.entity.Incident;
import com.urbanpulse.entity.Report;
import com.urbanpulse.entity.StatusChange;
import com.urbanpulse.entity.User;
import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.enums.ReportLinkType;
import com.urbanpulse.enums.Role;
import com.urbanpulse.repository.AttachmentRepository;
import com.urbanpulse.repository.IncidentRepository;
import com.urbanpulse.repository.StatusChangeRepository;
import com.urbanpulse.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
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
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Grouping suggestions, merge and split of incidents (issue #118, ADR-26 and ADR-27).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class IncidentGroupingControllerTest {

    // In the sea, far from the incidents of the initial data.
    private static final double LATITUDE = 36.5185;
    private static final double LONGITUDE = -4.3205;
    // About 11 m, 22 m and 56 m to the north.
    private static final double NEARBY_LATITUDE = LATITUDE + 0.0001;
    private static final double LESS_NEARBY_LATITUDE = LATITUDE + 0.0002;
    private static final double FAR_LATITUDE = LATITUDE + 0.0005;
    private static final LocalDateTime REPORTED_AT = LocalDateTime.now().minusDays(5).truncatedTo(ChronoUnit.SECONDS);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private IncidentRepository incidentRepository;

    @Autowired
    private StatusChangeRepository statusChangeRepository;

    @Autowired
    private AttachmentRepository attachmentRepository;

    @Autowired
    private EntityManager entityManager;

    private User operator;

    @BeforeEach
    void createOperator() {
        operator = createUser(Role.OPERATOR);
    }

    // ---------------------------------------------------------------- suggestions

    @Test
    void shouldSuggestActiveNearbyIncidentsOfTheSameCategoryClosestFirst() throws Exception {
        UUID incidentId = createIncident("STREET", IncidentStatus.REPORTED, LATITUDE);
        UUID second = createIncident("STREET", IncidentStatus.ASSIGNED, LESS_NEARBY_LATITUDE);
        UUID first = createIncident("street", IncidentStatus.REOPENED, NEARBY_LATITUDE);
        createIncident("WATER", IncidentStatus.REPORTED, NEARBY_LATITUDE);
        createIncident("STREET", IncidentStatus.REPORTED, FAR_LATITUDE);
        createIncident("STREET", IncidentStatus.CLOSED, NEARBY_LATITUDE);

        getSuggestions(incidentId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].incidentId", contains(first.toString(), second.toString())))
                .andExpect(jsonPath("$[0].status", is("REOPENED")))
                .andExpect(jsonPath("$[0].distanceMeters", is(11.1)))
                .andExpect(jsonPath("$[0].reportCount", is(1)))
                .andExpect(jsonPath("$[0].title", is("Bache")));
    }

    @Test
    void shouldSuggestTenIncidentsAtMost() throws Exception {
        UUID incidentId = createIncident("STREET", IncidentStatus.REPORTED, LATITUDE);
        for (int index = 0; index < 12; index++) {
            createIncident("STREET", IncidentStatus.REPORTED, NEARBY_LATITUDE);
        }

        getSuggestions(incidentId).andExpect(jsonPath("$", hasSize(10)));
    }

    @Test
    void shouldNotSuggestAnythingForAnIncidentThatIsNoLongerActive() throws Exception {
        UUID incidentId = createIncident("STREET", IncidentStatus.CLOSED, LATITUDE);
        createIncident("STREET", IncidentStatus.REPORTED, NEARBY_LATITUDE);

        getSuggestions(incidentId).andExpect(status().isOk()).andExpect(jsonPath("$", empty()));
    }

    @Test
    void shouldNotSuggestADismissedPairAgainFromEitherSide() throws Exception {
        UUID incidentId = createIncident("STREET", IncidentStatus.REPORTED, LATITUDE);
        UUID dismissed = createIncident("STREET", IncidentStatus.REPORTED, NEARBY_LATITUDE);
        UUID other = createIncident("STREET", IncidentStatus.REPORTED, NEARBY_LATITUDE);

        dismiss(incidentId, dismissed).andExpect(status().isNoContent());
        // Dismissing twice is harmless.
        dismiss(incidentId, dismissed).andExpect(status().isNoContent());

        getSuggestions(incidentId).andExpect(jsonPath("$[*].incidentId", contains(other.toString())));
        getSuggestions(dismissed).andExpect(jsonPath("$[*].incidentId", contains(other.toString())));
    }

    @Test
    void shouldRejectDismissingAnUnknownIncidentOrItself() throws Exception {
        UUID incidentId = createIncident("STREET", IncidentStatus.REPORTED, LATITUDE);

        dismiss(incidentId, UUID.randomUUID()).andExpect(status().isNotFound());
        dismiss(incidentId, incidentId).andExpect(status().isBadRequest());
        getSuggestions(UUID.randomUUID()).andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------- merge

    @ParameterizedTest
    @EnumSource(value = IncidentStatus.class, names = {"REPORTED", "VALIDATED"})
    void shouldMergeADuplicateIntoThePrincipal(IncidentStatus duplicateStatus) throws Exception {
        UUID principalId = createIncident("STREET", IncidentStatus.IN_PROGRESS, LATITUDE);
        UUID duplicateId = createIncident("STREET", duplicateStatus, NEARBY_LATITUDE);
        UUID reportId = reload(duplicateId).getReports().get(0).getId();
        UUID attachmentId = createAttachment(duplicateId, reportId);

        merge(principalId, "\"" + duplicateId + "\"", "Es el mismo bache")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(principalId.toString())))
                .andExpect(jsonPath("$.status", is("IN_PROGRESS")))
                .andExpect(jsonPath("$.reportCount", is(2)))
                .andExpect(jsonPath("$.mergedIntoIncidentId").doesNotExist());

        Incident principal = reload(principalId);
        assertThat(principal.getReports()).hasSize(2)
                .filteredOn(report -> report.getId().equals(reportId))
                .extracting(Report::getLinkType).containsExactly(ReportLinkType.MERGED);
        assertThat(attachmentRepository.findById(attachmentId)).get()
                .extracting(Attachment::getIncidentId, Attachment::getReportId)
                .containsExactly(principalId, reportId);
        Incident duplicate = reload(duplicateId);
        assertThat(duplicate.getStatus()).isEqualTo(IncidentStatus.MERGED);
        assertThat(duplicate.getMergedIntoIncidentId()).isEqualTo(principalId);
        assertThat(duplicate.getReports()).isEmpty();
        StatusChange change = statusChangeRepository.findByIncidentIdOrderByChangedAtAsc(duplicateId).get(0);
        assertThat(change.getPreviousStatus()).isEqualTo(duplicateStatus);
        assertThat(change.getNewStatus()).isEqualTo(IncidentStatus.MERGED);
        assertThat(change.getReason()).isEqualTo("Es el mismo bache");
        assertThat(change.getActorId()).isEqualTo(operator.getId());
    }

    @Test
    void shouldMergeSeveralDuplicatesAtOnce() throws Exception {
        UUID principalId = createIncident("STREET", IncidentStatus.REPORTED, LATITUDE);
        UUID first = createIncident("STREET", IncidentStatus.REPORTED, NEARBY_LATITUDE);
        UUID second = createIncident("STREET", IncidentStatus.VALIDATED, NEARBY_LATITUDE);

        merge(principalId, "\"" + first + "\", \"" + second + "\", \"" + first + "\"", "Tres avisos del mismo bache")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reportCount", is(3)));

        assertThat(reload(first).getStatus()).isEqualTo(IncidentStatus.MERGED);
        assertThat(reload(second).getStatus()).isEqualTo(IncidentStatus.MERGED);
    }

    @ParameterizedTest
    @EnumSource(value = IncidentStatus.class, names = {"REPORTED", "VALIDATED"}, mode = EnumSource.Mode.EXCLUDE)
    void shouldNotAbsorbAnIncidentWithWorkStartedOrFinished(IncidentStatus duplicateStatus) throws Exception {
        UUID principalId = createIncident("STREET", IncidentStatus.VALIDATED, LATITUDE);
        UUID valid = createIncident("STREET", IncidentStatus.REPORTED, LATITUDE);
        UUID invalid = createIncident("STREET", duplicateStatus, LATITUDE);

        merge(principalId, "\"" + valid + "\", \"" + invalid + "\"", "Duplicadas")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("INCIDENT_STATE_CONFLICT")))
                .andExpect(jsonPath("$.detail", is(duplicateStatus == IncidentStatus.MERGED
                        ? "La incidencia \"Bache\" ya se ha fusionado con otra."
                        : "La incidencia \"Bache\" ya no se puede fusionar con otra: solo se puede antes de asignarla.")))
                .andExpect(jsonPath("$.requestId").exists())
                .andExpect(header().exists("X-Request-ID"));

        // All or nothing: the valid one stays as it was.
        assertThat(reload(valid).getStatus()).isEqualTo(IncidentStatus.REPORTED);
        assertThat(reload(principalId).getReportCount()).isEqualTo(1);
    }

    @ParameterizedTest
    @EnumSource(value = IncidentStatus.class, names = {"RESOLVED", "CLOSED", "REJECTED", "MERGED"})
    void shouldNotMergeIntoAnIncidentThatIsNotActive(IncidentStatus principalStatus) throws Exception {
        UUID principalId = createIncident("STREET", principalStatus, LATITUDE);
        UUID duplicateId = createIncident("STREET", IncidentStatus.REPORTED, LATITUDE);

        merge(principalId, "\"" + duplicateId + "\"", "Duplicada")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("INCIDENT_STATE_CONFLICT")));
    }

    @Test
    void shouldValidateTheMergeRequest() throws Exception {
        UUID principalId = createIncident("STREET", IncidentStatus.REPORTED, LATITUDE);
        UUID duplicateId = createIncident("STREET", IncidentStatus.REPORTED, LATITUDE);

        merge(principalId, "\"" + duplicateId + "\"", "  ")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors[0].field", is("reason")));
        merge(principalId, "", "Sin duplicadas")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors[0].field", is("sourceIncidentIds")));
        merge(principalId, "\"" + principalId + "\"", "Consigo misma").andExpect(status().isBadRequest());
        merge(principalId, "\"" + UUID.randomUUID() + "\"", "No existe").andExpect(status().isNotFound());
        merge(UUID.randomUUID(), "\"" + duplicateId + "\"", "No existe").andExpect(status().isNotFound());
    }

    @Test
    void shouldLinkTheMergedIncidentToThePrincipalAndHideItByDefault() throws Exception {
        String category = "TEST_" + UUID.randomUUID();
        UUID principalId = createIncident(category, IncidentStatus.REPORTED, LATITUDE);
        UUID duplicateId = createIncident(category, IncidentStatus.REPORTED, LATITUDE);
        String summaryBefore = getAnalyticsSummary();

        merge(principalId, "\"" + duplicateId + "\"", "Duplicada").andExpect(status().isOk());

        mockMvc.perform(get("/api/incidents/" + duplicateId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("MERGED")))
                .andExpect(jsonPath("$.mergedIntoIncidentId", is(principalId.toString())));
        mockMvc.perform(get("/api/incidents").param("category", category))
                .andExpect(jsonPath("$.content[*].id", contains(principalId.toString())));
        mockMvc.perform(get("/api/incidents").param("category", category).param("status", "MERGED"))
                .andExpect(jsonPath("$.content[*].id", contains(duplicateId.toString())));
        mockMvc.perform(get("/api/incidents/map")
                        .param("minLatitude", "36.5").param("maxLatitude", "36.6")
                        .param("minLongitude", "-4.4").param("maxLongitude", "-4.3"))
                .andExpect(jsonPath("$.items[*].id", hasItem(principalId.toString())))
                .andExpect(jsonPath("$.items[*].id", not(hasItem(duplicateId.toString()))));
        String summaryAfter = getAnalyticsSummary();
        assertThat(JsonPath.<Integer>read(summaryAfter, "$.totalIncidents"))
                .isEqualTo(JsonPath.<Integer>read(summaryBefore, "$.totalIncidents") - 1);
        assertThat(JsonPath.<Integer>read(summaryAfter, "$.incidentsLast30Days"))
                .isEqualTo(JsonPath.<Integer>read(summaryBefore, "$.incidentsLast30Days") - 1);
        assertThat(JsonPath.<Integer>read(summaryAfter, "$.byCategory." + category)).isEqualTo(1);
        assertThat(JsonPath.<Map<String, Integer>>read(summaryAfter, "$.byStatus")).doesNotContainKey("MERGED");
    }

    @Test
    void shouldNotAllowMergingWithAPlainStatusChange() throws Exception {
        UUID incidentId = createIncident("STREET", IncidentStatus.REPORTED, LATITUDE);

        mockMvc.perform(patch("/api/incidents/" + incidentId)
                        .with(user(operator.getEmail()).roles("OPERATOR")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"MERGED\", \"reason\": \"Duplicada\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("INVALID_TRANSITION")));
    }

    // ---------------------------------------------------------------- reports sent to a merged incident

    @Test
    void shouldAddAReportForAMergedIncidentToThePrincipal() throws Exception {
        // The principal is beyond the radius: the operator already decided that it is the same problem.
        UUID finalId = createIncident("STREET", IncidentStatus.REPORTED, FAR_LATITUDE);
        UUID middleId = createIncident("STREET", IncidentStatus.REPORTED, LATITUDE);
        UUID duplicateId = createIncident("STREET", IncidentStatus.REPORTED, LATITUDE);
        merge(middleId, "\"" + duplicateId + "\"", "Duplicada").andExpect(status().isOk());
        merge(finalId, "\"" + middleId + "\"", "Duplicada otra vez").andExpect(status().isOk());

        submitReport(duplicateId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.incidentId", is(finalId.toString())))
                .andExpect(jsonPath("$.linkType", is("CITIZEN_CONFIRMED")));

        assertThat(reload(finalId).getReportCount()).isEqualTo(4);
        assertThat(reload(duplicateId).getReportCount()).isZero();
    }

    @Test
    void shouldNotAddTheReportWhenThePrincipalIsNoLongerActive() throws Exception {
        UUID principalId = createIncident("STREET", IncidentStatus.REPORTED, LATITUDE);
        UUID duplicateId = createIncident("STREET", IncidentStatus.REPORTED, LATITUDE);
        merge(principalId, "\"" + duplicateId + "\"", "Duplicada").andExpect(status().isOk());
        reload(principalId).setStatus(IncidentStatus.CLOSED);
        entityManager.flush();

        submitReport(duplicateId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("REPORT_TARGET_NOT_ELIGIBLE")));
    }

    // ---------------------------------------------------------------- split

    @Test
    void shouldSplitReportsIntoANewIncident() throws Exception {
        UUID sourceId = createIncident("STREET", IncidentStatus.IN_PROGRESS, LATITUDE);
        UUID later = addReport(sourceId, "Otra farola, más tarde", "LIGHTING", REPORTED_AT.plusDays(2));
        UUID earlier = addReport(sourceId, "Farola fundida", "LIGHTING", REPORTED_AT.plusDays(1));
        UUID attachmentId = createAttachment(sourceId, earlier);

        String body = split(sourceId, splitJson("\"" + later + "\", \"" + earlier + "\"", null, "Farola fundida en la esquina", "Es otro problema"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("REPORTED")))
                .andExpect(jsonPath("$.title", is("Farola fundida en la esquina")))
                .andExpect(jsonPath("$.description", is("Farola fundida")))
                .andExpect(jsonPath("$.category", is("LIGHTING")))
                .andExpect(jsonPath("$.reportCount", is(2)))
                .andReturn().getResponse().getContentAsString();

        UUID createdId = UUID.fromString(JsonPath.read(body, "$.id"));
        Incident created = reload(createdId);
        assertThat(created.getCreatedAt()).isEqualTo(REPORTED_AT.plusDays(1));
        assertThat(created.getLastReportedAt()).isEqualTo(REPORTED_AT.plusDays(2));
        assertThat(created.getReports()).extracting(Report::getLinkType).containsOnly(ReportLinkType.SPLIT);
        assertThat(attachmentRepository.findById(attachmentId)).get()
                .extracting(Attachment::getIncidentId).isEqualTo(createdId);
        assertThat(statusChangeRepository.findByIncidentIdOrderByChangedAtAsc(createdId)).singleElement()
                .satisfies(change -> {
                    assertThat(change.getNewStatus()).isEqualTo(IncidentStatus.REPORTED);
                    assertThat(change.getReason()).isEqualTo("Es otro problema");
                    assertThat(change.getActorId()).isEqualTo(operator.getId());
                });
        Incident source = reload(sourceId);
        assertThat(source.getReportCount()).isEqualTo(1);
        assertThat(source.getStatus()).isEqualTo(IncidentStatus.IN_PROGRESS);
        assertThat(source.getLastReportedAt()).isEqualTo(REPORTED_AT);
    }

    @Test
    void shouldSplitReportsIntoAnotherActiveIncident() throws Exception {
        UUID sourceId = createIncident("STREET", IncidentStatus.VALIDATED, LATITUDE);
        UUID reportId = addReport(sourceId, "Este es otro bache", "STREET", REPORTED_AT.plusDays(1));
        UUID otherId = createIncident("STREET", IncidentStatus.ASSIGNED, FAR_LATITUDE);

        split(sourceId, splitJson("\"" + reportId + "\"", otherId, null, "Se refiere al otro bache"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(otherId.toString())))
                .andExpect(jsonPath("$.status", is("ASSIGNED")))
                .andExpect(jsonPath("$.reportCount", is(2)));

        assertThat(reload(sourceId).getReportCount()).isEqualTo(1);
    }

    @Test
    void shouldUndoAMergeBySplittingTheReportsThatCameWithIt() throws Exception {
        UUID principalId = createIncident("STREET", IncidentStatus.REPORTED, LATITUDE);
        UUID duplicateId = createIncident("STREET", IncidentStatus.REPORTED, LATITUDE);
        UUID reportId = reload(duplicateId).getReports().get(0).getId();
        merge(principalId, "\"" + duplicateId + "\"", "Duplicada").andExpect(status().isOk());

        split(principalId, splitJson("\"" + reportId + "\"", null, "Bache", "No eran el mismo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reportCount", is(1)));

        assertThat(reload(principalId).getReportCount()).isEqualTo(1);
        assertThat(reload(duplicateId).getStatus()).isEqualTo(IncidentStatus.MERGED);
    }

    @Test
    void shouldNotSuggestMergingAgainWhatAnOperatorHasJustSplit() throws Exception {
        UUID sourceId = createIncident("STREET", IncidentStatus.REPORTED, LATITUDE);
        UUID reportId = addReport(sourceId, "Segundo aviso", "STREET", REPORTED_AT.plusDays(1));

        split(sourceId, splitJson("\"" + reportId + "\"", null, "Otro bache", "Es otro bache"))
                .andExpect(status().isOk());

        getSuggestions(sourceId).andExpect(jsonPath("$", empty()));
    }

    @Test
    void shouldNotLeaveTheSourceWithoutReports() throws Exception {
        UUID sourceId = createIncident("STREET", IncidentStatus.REPORTED, LATITUDE);
        UUID onlyReport = reload(sourceId).getReports().get(0).getId();

        split(sourceId, splitJson("\"" + onlyReport + "\"", null, "Nueva", "Error"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("INCIDENT_STATE_CONFLICT")));
    }

    @Test
    void shouldRejectAReportThatIsNotInTheIncident() throws Exception {
        UUID sourceId = createIncident("STREET", IncidentStatus.REPORTED, LATITUDE);
        addReport(sourceId, "Segundo aviso", "STREET", REPORTED_AT.plusDays(1));

        split(sourceId, splitJson("\"" + UUID.randomUUID() + "\"", null, "Nueva", "Error"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("INCIDENT_STATE_CONFLICT")));
    }

    @ParameterizedTest
    @EnumSource(value = IncidentStatus.class, names = {"CLOSED", "REJECTED", "MERGED"})
    void shouldNotSplitAFinishedIncident(IncidentStatus sourceStatus) throws Exception {
        UUID sourceId = createIncident("STREET", sourceStatus, LATITUDE);
        UUID reportId = addReport(sourceId, "Segundo aviso", "STREET", REPORTED_AT.plusDays(1));

        split(sourceId, splitJson("\"" + reportId + "\"", null, "Nueva", "Error"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("INCIDENT_STATE_CONFLICT")));
    }

    @Test
    void shouldNotSplitIntoAnIncidentThatIsNotActive() throws Exception {
        UUID sourceId = createIncident("STREET", IncidentStatus.REPORTED, LATITUDE);
        UUID reportId = addReport(sourceId, "Segundo aviso", "STREET", REPORTED_AT.plusDays(1));
        UUID closedId = createIncident("STREET", IncidentStatus.CLOSED, LATITUDE);

        split(sourceId, splitJson("\"" + reportId + "\"", closedId, null, "Error"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("INCIDENT_STATE_CONFLICT")));
    }

    @Test
    void shouldValidateTheSplitRequest() throws Exception {
        UUID sourceId = createIncident("STREET", IncidentStatus.REPORTED, LATITUDE);
        UUID reportId = addReport(sourceId, "Segundo aviso", "STREET", REPORTED_AT.plusDays(1));

        split(sourceId, splitJson("\"" + reportId + "\"", null, null, "Error"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors[0].field", is("title")))
                .andExpect(jsonPath("$.errors[0].message", is("El título es obligatorio")));
        split(sourceId, splitJson("", null, "Nueva", "Error"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors[0].field", is("reportIds")));
        split(sourceId, splitJson("\"" + reportId + "\"", null, "Nueva", ""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors[0].field", is("reason")));
        split(sourceId, splitJson("\"" + reportId + "\"", sourceId, null, "Error"))
                .andExpect(status().isBadRequest());
        split(sourceId, splitJson("\"" + reportId + "\"", UUID.randomUUID(), null, "Error"))
                .andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------- reports of an incident

    @Test
    void shouldListTheReportsOfAnIncidentOldestFirstWithoutTheirAuthor() throws Exception {
        UUID incidentId = createIncident("STREET", IncidentStatus.REPORTED, LATITUDE);
        UUID second = addReport(incidentId, "Segundo aviso", "STREET", REPORTED_AT.plusDays(1));
        UUID first = reload(incidentId).getReports().get(0).getId();

        mockMvc.perform(get("/api/incidents/" + incidentId + "/reports")
                        .with(user(operator.getEmail()).roles("TECHNICIAN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].reportId", contains(first.toString(), second.toString())))
                .andExpect(jsonPath("$.content[1].description", is("Segundo aviso")))
                .andExpect(jsonPath("$.content[1].linkType", is("CITIZEN_CONFIRMED")))
                .andExpect(jsonPath("$.content[1].reporterId").doesNotExist())
                .andExpect(jsonPath("$.totalElements", is(2)))
                .andExpect(jsonPath("$.size", is(20)));
        mockMvc.perform(get("/api/incidents/" + UUID.randomUUID() + "/reports")
                        .with(user(operator.getEmail()).roles("OPERATOR")))
                .andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------- permissions

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"CITIZEN", "TECHNICIAN", "ANALYST", "AUDITOR"})
    void shouldForbidGroupingToAnyoneButOperatorsAndAdmins(Role role) throws Exception {
        String url = "/api/incidents/" + createIncident("STREET", IncidentStatus.REPORTED, LATITUDE);

        mockMvc.perform(get(url + "/grouping-suggestions").with(user("someone@urbanpulse.test").roles(role.name())))
                .andExpect(status().isForbidden());
        for (String path : new String[]{"/merge", "/split", "/grouping-suggestions/" + UUID.randomUUID() + "/dismiss"}) {
            mockMvc.perform(post(url + path)
                            .with(user("someone@urbanpulse.test").roles(role.name())).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isForbidden());
        }
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"CITIZEN", "ANALYST", "AUDITOR"})
    void shouldForbidReadingTheReportsToAnyoneButMunicipalStaff(Role role) throws Exception {
        UUID incidentId = createIncident("STREET", IncidentStatus.REPORTED, LATITUDE);

        mockMvc.perform(get("/api/incidents/" + incidentId + "/reports")
                        .with(user("someone@urbanpulse.test").roles(role.name())))
                .andExpect(status().isForbidden());
    }

    @Test
    void shouldRequireASession() throws Exception {
        String url = "/api/incidents/" + createIncident("STREET", IncidentStatus.REPORTED, LATITUDE);

        mockMvc.perform(get(url + "/grouping-suggestions")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(url + "/reports")).andExpect(status().isUnauthorized());
        mockMvc.perform(post(url + "/merge").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions getSuggestions(UUID incidentId) throws Exception {
        return mockMvc.perform(get("/api/incidents/" + incidentId + "/grouping-suggestions")
                .with(user(operator.getEmail()).roles("OPERATOR")));
    }

    private ResultActions dismiss(UUID incidentId, UUID candidateId) throws Exception {
        return mockMvc.perform(post("/api/incidents/" + incidentId + "/grouping-suggestions/" + candidateId + "/dismiss")
                .with(user(operator.getEmail()).roles("OPERATOR")).with(csrf()));
    }

    private ResultActions merge(UUID targetId, String quotedSourceIds, String reason) throws Exception {
        return postAsOperator("/api/incidents/" + targetId + "/merge",
                "{\"sourceIncidentIds\": [" + quotedSourceIds + "], \"reason\": \"" + reason + "\"}");
    }

    private ResultActions split(UUID incidentId, String json) throws Exception {
        return postAsOperator("/api/incidents/" + incidentId + "/split", json);
    }

    private String splitJson(String quotedReportIds, UUID targetId, String title, String reason) {
        return "{\"reportIds\": [" + quotedReportIds + "], "
                + (targetId == null ? "" : "\"targetIncidentId\": \"" + targetId + "\", ")
                + (title == null ? "" : "\"title\": \"" + title + "\", ")
                + "\"reason\": \"" + reason + "\"}";
    }

    private ResultActions postAsOperator(String url, String json) throws Exception {
        ResultActions result = mockMvc.perform(post(url)
                .with(user(operator.getEmail()).roles("OPERATOR")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json));
        entityManager.flush();
        entityManager.clear();
        return result;
    }

    private ResultActions submitReport(UUID targetId) throws Exception {
        return mockMvc.perform(post("/api/reports")
                .with(user(createUser(Role.CITIZEN).getEmail()).roles("CITIZEN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"description\": \"Yo también lo he visto\", \"category\": \"STREET\", "
                        + "\"latitude\": " + LATITUDE + ", \"longitude\": " + LONGITUDE + ", "
                        + "\"targetIncidentId\": \"" + targetId + "\"}"));
    }

    private String getAnalyticsSummary() throws Exception {
        return mockMvc.perform(get("/api/analytics/summary").with(user(operator.getEmail()).roles("OPERATOR")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private UUID createIncident(String category, IncidentStatus incidentStatus, double latitude) {
        Incident incident = new Incident();
        incident.setTitle("Bache");
        incident.setDescription("Hay un bache hondo");
        incident.setCategory(category);
        incident.setLatitude(latitude);
        incident.setLongitude(LONGITUDE);
        incident.setStatus(incidentStatus);
        incident.setCreatedAt(REPORTED_AT);
        incident.addOriginalReport(createUser(Role.CITIZEN).getId());
        UUID id = incidentRepository.saveAndFlush(incident).getId();
        entityManager.clear();
        return id;
    }

    private UUID addReport(UUID incidentId, String description, String category, LocalDateTime reportedAt) {
        Report report = reload(incidentId).addConfirmedReport(createUser(Role.CITIZEN).getId(), description, category,
                LATITUDE, LONGITUDE, reportedAt);
        entityManager.flush();
        return report.getId();
    }

    private UUID createAttachment(UUID incidentId, UUID reportId) {
        Attachment attachment = new Attachment();
        attachment.setIncident(reload(incidentId));
        attachment.setReportId(reportId);
        attachment.setFilename("informe.pdf");
        attachment.setContentType("application/pdf");
        attachment.setSize(10L);
        attachment.setStorageLocation(UUID.randomUUID().toString());
        return attachmentRepository.saveAndFlush(attachment).getId();
    }

    private User createUser(Role role) {
        User user = new User();
        user.setName("Persona de prueba");
        user.setEmail("grouping." + UUID.randomUUID() + "@urbanpulse.test");
        user.setRole(role);
        user.setActive(true);
        return userRepository.saveAndFlush(user);
    }

    private Incident reload(UUID incidentId) {
        entityManager.flush();
        entityManager.clear();
        return incidentRepository.findById(incidentId).orElseThrow(AssertionError::new);
    }
}

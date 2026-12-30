package com.urbanpulse.outbox;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import com.urbanpulse.dto.UpdateIncidentStatusRequest;
import com.urbanpulse.entity.Incident;
import com.urbanpulse.entity.OutboxEvent;
import com.urbanpulse.entity.User;
import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.enums.Role;
import com.urbanpulse.repository.IncidentRepository;
import com.urbanpulse.repository.OutboxEventRepository;
import com.urbanpulse.repository.StatusChangeRepository;
import com.urbanpulse.repository.UserRepository;
import com.urbanpulse.service.IncidentService;
import com.urbanpulse.tracing.RequestId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Every status of an incident leaves its audit event in the outbox, in the same transaction as its
 * StatusChange (issue #115, ADR-34 and ADR-35).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class IncidentAuditEventsTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private IncidentService incidentService;

    @Autowired
    private IncidentRepository incidentRepository;

    @Autowired
    private StatusChangeRepository statusChangeRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void shouldRecordIncidentReportedWithItsAuthor() throws Exception {
        User citizen = createUser(Role.CITIZEN);

        UUID incidentId = reportIncident(citizen, "/api/reports", "$.incidentId");

        assertIncidentReported(incidentId, citizen);
    }

    @Test
    void shouldRecordIncidentReportedFromTheDeprecatedEndpointToo() throws Exception {
        User citizen = createUser(Role.CITIZEN);

        UUID incidentId = reportIncident(citizen, "/api/incidents", "$.id");

        assertIncidentReported(incidentId, citizen);
    }

    @Test
    void shouldRecordIncidentStatusChangedOnATransition() throws Exception {
        User operator = createUser(Role.OPERATOR);
        UUID incidentId = createIncident(IncidentStatus.REPORTED);

        perform(operator, patch("/api/incidents/" + incidentId),
                "{\"status\": \"REJECTED\", \"reason\": \" Fuera del municipio \"}").andExpect(status().isOk());

        JsonNode envelope = singleEventOf(incidentId);
        assertStatusChanged(envelope, "REPORTED", "REJECTED", "Fuera del municipio");
        assertActor(envelope, operator);
    }

    @Test
    void shouldRecordIncidentStatusChangedWhenAssigning() throws Exception {
        User operator = createUser(Role.OPERATOR);
        UUID incidentId = createIncident(IncidentStatus.VALIDATED);

        perform(operator, post("/api/incidents/" + incidentId + "/assignments"),
                "{\"department\": \"MOVILIDAD\"}").andExpect(status().isCreated());

        JsonNode envelope = singleEventOf(incidentId);
        assertStatusChanged(envelope, "VALIDATED", "ASSIGNED", "Asignada a MOVILIDAD");
        assertActor(envelope, operator);
    }

    @Test
    void shouldRecordIncidentStatusChangedForEachMergedIncident() throws Exception {
        User operator = createUser(Role.OPERATOR);
        UUID targetId = createIncident(IncidentStatus.VALIDATED);
        UUID firstSourceId = createIncident(IncidentStatus.REPORTED);
        UUID secondSourceId = createIncident(IncidentStatus.VALIDATED);
        // The merge increments the versions in the database, so the rows must already be there.
        incidentRepository.flush();

        perform(operator, post("/api/incidents/" + targetId + "/merge"),
                "{\"sourceIncidentIds\": [\"" + firstSourceId + "\", \"" + secondSourceId + "\"], "
                        + "\"reason\": \" Mismo semáforo \"}").andExpect(status().isOk());

        JsonNode first = singleEventOf(firstSourceId);
        assertStatusChanged(first, "REPORTED", "MERGED", "Mismo semáforo");
        assertActor(first, operator);
        assertStatusChanged(singleEventOf(secondSourceId), "VALIDATED", "MERGED", "Mismo semáforo");
        // The status of the target does not change.
        assertThat(eventsOf(targetId)).isEmpty();
    }

    @Test
    void shouldRecordIncidentReportedForTheIncidentCreatedByASplit() throws Exception {
        User operator = createUser(Role.OPERATOR);
        UUID sourceId = reportIncident(createUser(Role.CITIZEN), "/api/reports", "$.incidentId");
        Incident source = incidentRepository.findById(sourceId).orElseThrow();
        source.addConfirmedReport(createUser(Role.CITIZEN).getId(), "Otro bache", "STREET", 36.7185, -4.4205,
                LocalDateTime.now());
        incidentRepository.flush();
        UUID movedReportId = source.getReports().get(1).getId();

        String body = perform(operator, post("/api/incidents/" + sourceId + "/split"),
                "{\"reportIds\": [\"" + movedReportId + "\"], \"title\": \"Otro bache\", "
                        + "\"reason\": \"Son dos baches\"}")
                .andExpect(status().is2xxSuccessful())
                .andReturn().getResponse().getContentAsString();

        assertIncidentReported(UUID.fromString(JsonPath.read(body, "$.id")), operator);
        // Only the event of its creation: the status of the source does not change.
        singleEventOf(sourceId);
    }

    @Test
    void shouldCopyTheRequestIdIntoTheCorrelationId() throws Exception {
        UUID incidentId = createIncident(IncidentStatus.REPORTED);

        perform(createUser(Role.OPERATOR),
                patch("/api/incidents/" + incidentId).header(RequestId.HEADER, "audit-test_42"),
                "{\"status\": \"VALIDATED\"}").andExpect(status().isOk());

        assertThat(singleEventOf(incidentId).get("correlationId").asText()).isEqualTo("audit-test_42");
    }

    // The two tests below run without a surrounding transaction, so the rollback is the real one of
    // the service. They delete what they create.

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldLeaveNothingWhenTheTransitionIsNotAllowed() throws Exception {
        User operator = createUser(Role.OPERATOR);
        UUID incidentId = createIncident(IncidentStatus.REPORTED);
        try {
            perform(operator, patch("/api/incidents/" + incidentId), "{\"status\": \"CLOSED\"}")
                    .andExpect(status().isUnprocessableEntity());

            assertNothingChanged(incidentId);
        } finally {
            incidentRepository.deleteById(incidentId);
            userRepository.deleteById(operator.getId());
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldDiscardTheStatusChangeAndItsEventWhenTheTransactionFailsLater() {
        UUID incidentId = createIncident(IncidentStatus.REPORTED);
        try {
            assertThatThrownBy(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                UpdateIncidentStatusRequest request = new UpdateIncidentStatusRequest();
                request.setStatus(IncidentStatus.VALIDATED);
                incidentService.transition(incidentId, request);
                // Both exist inside the transaction, so the check after it is meaningful.
                assertThat(statusChangeRepository.findByIncidentIdOrderByChangedAtAsc(incidentId)).hasSize(1);
                assertThat(eventsOf(incidentId)).hasSize(1);
                throw new IllegalStateException("Later failure");
            })).isInstanceOf(IllegalStateException.class).hasMessage("Later failure");

            assertNothingChanged(incidentId);
        } finally {
            incidentRepository.deleteById(incidentId);
        }
    }

    // ---------------------------------------------------------------- helpers

    private void assertNothingChanged(UUID incidentId) {
        assertThat(incidentRepository.findById(incidentId)).get()
                .extracting(Incident::getStatus).isEqualTo(IncidentStatus.REPORTED);
        assertThat(statusChangeRepository.findByIncidentIdOrderByChangedAtAsc(incidentId)).isEmpty();
        assertThat(eventsOf(incidentId)).isEmpty();
    }

    private void assertIncidentReported(UUID incidentId, User author) {
        JsonNode envelope = singleEventOf(incidentId);
        assertThat(envelope.get("eventType").asText()).isEqualTo("IncidentReported");
        assertThat(envelope.get("payload").get("category").asText()).isEqualTo("STREET");
        assertThat(envelope.get("payload").get("latitude").asDouble()).isEqualTo(36.7185);
        assertThat(envelope.get("payload").get("longitude").asDouble()).isEqualTo(-4.4205);
        assertThat(envelope.get("payload").get("status").asText()).isEqualTo("REPORTED");
        assertActor(envelope, author);
    }

    private void assertStatusChanged(JsonNode envelope, String previousStatus, String newStatus, String reason) {
        assertThat(envelope.get("eventType").asText()).isEqualTo("IncidentStatusChanged");
        assertThat(envelope.get("payload").get("previousStatus").asText()).isEqualTo(previousStatus);
        assertThat(envelope.get("payload").get("newStatus").asText()).isEqualTo(newStatus);
        assertThat(envelope.get("payload").get("reason").asText()).isEqualTo(reason);
    }

    private void assertActor(JsonNode envelope, User user) {
        assertThat(envelope.get("actor").get("actorId").asText()).isEqualTo(user.getId().toString());
        assertThat(envelope.get("actor").get("role").asText()).isEqualTo(user.getRole().name());
    }

    private JsonNode singleEventOf(UUID incidentId) {
        List<JsonNode> events = eventsOf(incidentId);
        assertThat(events).hasSize(1);
        return events.get(0);
    }

    private List<JsonNode> eventsOf(UUID incidentId) {
        List<JsonNode> envelopes = new ArrayList<>();
        for (OutboxEvent event : outboxEventRepository.findAll()) {
            JsonNode envelope = readTree(event.getPayload());
            if (incidentId.toString().equals(envelope.path("incidentId").asText())) {
                envelopes.add(envelope);
            }
        }
        return envelopes;
    }

    private JsonNode readTree(String json) {
        try {
            return objectMapper.readTree(json);
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private UUID reportIncident(User author, String path, String idPath) throws Exception {
        String body = perform(author, post(path), "{\"title\": \"Bache en la Alameda\", "
                + "\"description\": \"Hay un bache hondo\", \"category\": \"STREET\", "
                + "\"latitude\": 36.7185, \"longitude\": -4.4205}")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(body, idPath));
    }

    private ResultActions perform(User author, MockHttpServletRequestBuilder request, String json) throws Exception {
        return mockMvc.perform(request
                .with(user(author.getEmail()).roles(author.getRole().name()))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private UUID createIncident(IncidentStatus status) {
        Incident incident = new Incident();
        incident.setTitle("Semáforo averiado");
        incident.setDescription("El semáforo permanece en rojo");
        incident.setCategory("TRAFFIC_LIGHT");
        incident.setLatitude(36.7213);
        incident.setLongitude(-4.4214);
        incident.setStatus(status);
        incident.setCreatedAt(LocalDateTime.now());
        return incidentRepository.save(incident).getId();
    }

    private User createUser(Role role) {
        User user = new User();
        user.setName("Persona auditada");
        user.setEmail("audit." + UUID.randomUUID() + "@urbanpulse.test");
        user.setRole(role);
        user.setActive(true);
        return userRepository.save(user);
    }
}

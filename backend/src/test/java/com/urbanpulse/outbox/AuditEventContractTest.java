package com.urbanpulse.outbox;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanpulse.entity.OutboxEvent;
import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.enums.Role;
import com.urbanpulse.repository.OutboxEventRepository;
import com.urbanpulse.service.AuthenticatedActor;
import com.urbanpulse.service.CurrentUserProvider;
import com.urbanpulse.tracing.RequestId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The events of the monolith have exactly the fields that audit-service expects (ADR-34).
 *
 * <p>The files in {@code src/test/resources/contracts} are a copy of
 * {@code audit-service/src/test/resources/contracts}, whose owner is the consumer. Do not edit them
 * here: if the contract changes there, copy them again.</p>
 */
@JsonTest
class AuditEventContractTest {

    @Autowired
    private ObjectMapper objectMapper;

    @AfterEach
    void clearRequestId() {
        MDC.remove(RequestId.MDC_KEY);
    }

    @Test
    void incidentReportedShouldMatchItsContract() throws IOException {
        assertSameFields("incident-reported-v1.json", AuditEventTypes.INCIDENT_REPORTED,
                new IncidentReportedPayload("LIGHTING", 36.7213, -4.4214, IncidentStatus.REPORTED));
    }

    @Test
    void incidentStatusChangedShouldMatchItsContract() throws IOException {
        assertSameFields("incident-status-changed-v1.json", AuditEventTypes.INCIDENT_STATUS_CHANGED,
                new IncidentStatusChangedPayload(IncidentStatus.REPORTED, IncidentStatus.REJECTED,
                        "Outside municipal jurisdiction"));
    }

    private void assertSameFields(String contractFile, String eventType, Object payload) throws IOException {
        JsonNode contract = readContract(contractFile);
        JsonNode envelope = recordAndRead(eventType, payload);

        assertThat(envelope.get("eventType")).isEqualTo(contract.get("eventType"));
        assertThat(envelope.get("schemaVersion")).isEqualTo(contract.get("schemaVersion"));
        assertThat(fieldNames(envelope)).containsExactlyInAnyOrderElementsOf(fieldNames(contract));
        assertThat(fieldNames(envelope.get("actor")))
                .containsExactlyInAnyOrderElementsOf(fieldNames(contract.get("actor")));
        // The payloads carry the same data as the contract, so the values must match too.
        assertThat(envelope.get("payload")).isEqualTo(contract.get("payload"));
    }

    private JsonNode recordAndRead(String eventType, Object payload) throws IOException {
        OutboxEventRepository outboxEventRepository = mock(OutboxEventRepository.class);
        CurrentUserProvider currentUserProvider = mock(CurrentUserProvider.class);
        when(currentUserProvider.getCurrentActor())
                .thenReturn(Optional.of(new AuthenticatedActor(UUID.randomUUID(), Role.OPERATOR)));
        MDC.put(RequestId.MDC_KEY, RequestId.generate());

        new AuditEventPublisher(outboxEventRepository, currentUserProvider, objectMapper)
                .record(eventType, UUID.randomUUID(), payload);

        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventRepository).save(captor.capture());
        return objectMapper.readTree(captor.getValue().getPayload());
    }

    private JsonNode readContract(String file) throws IOException {
        try (InputStream json = new ClassPathResource("contracts/" + file).getInputStream()) {
            return objectMapper.readTree(json);
        }
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }
}

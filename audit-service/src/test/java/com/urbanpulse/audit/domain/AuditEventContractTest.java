package com.urbanpulse.audit.domain;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// Consumer-driven contract of the audit events (ADR-34). The JSON files in
// src/test/resources/contracts are also the contract of the monolith's publisher (#115).
@JsonTest
class AuditEventContractTest {

    private static final String INCIDENT_REPORTED = "incident-reported-v1.json";
    private static final String STATUS_CHANGED = "incident-status-changed-v1.json";
    private static final String STATUS_CHANGED_V99 = "incident-status-changed-v99.json";
    private static final String USER_ACCOUNT_CREATED = "user-account-created-v1.json";

    private static final UUID INCIDENT_ID = UUID.fromString("a3d5c7e9-1f2b-4a6c-8e0d-5b7f9a1c3e10");

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void readsIncidentReported() throws IOException {
        AuditEventEnvelope event = readEvent(INCIDENT_REPORTED);

        assertThat(event.getEventId()).isEqualTo(UUID.fromString("6f1c2a7e-3b84-4c1d-9a52-0d7e8b1f4a01"));
        assertThat(event.getEventType()).isEqualTo(AuditEventTypes.INCIDENT_REPORTED);
        assertThat(event.getSchemaVersion()).isEqualTo(1);
        assertThat(event.getOccurredAt()).isEqualTo(Instant.parse("2026-12-01T09:30:00Z"));
        assertThat(event.getIncidentId()).isEqualTo(INCIDENT_ID);
        assertActor(event, "c1b2a394-8576-4d3e-9f10-2a4b6c8d0e21", "CITIZEN");
        assertThat(event.getCorrelationId()).isEqualTo("2f9d4b6a-7c81-4e35-b0a9-6d1e3f5a7c30");

        JsonNode payload = event.getPayload();
        assertThat(payload.fieldNames()).toIterable()
                .containsExactlyInAnyOrder("category", "latitude", "longitude", "status");
        assertThat(payload.get("category").asText()).isEqualTo("LIGHTING");
        assertThat(payload.get("latitude").asDouble()).isEqualTo(36.7213);
        assertThat(payload.get("longitude").asDouble()).isEqualTo(-4.4214);
        assertThat(payload.get("status").asText()).isEqualTo("REPORTED");
    }

    @Test
    void readsIncidentStatusChanged() throws IOException {
        AuditEventEnvelope event = readEvent(STATUS_CHANGED);

        assertThat(event.getEventId()).isEqualTo(UUID.fromString("7a2d3b8f-4c95-4d2e-8b63-1e8f9c2a5b02"));
        assertThat(event.getEventType()).isEqualTo(AuditEventTypes.INCIDENT_STATUS_CHANGED);
        assertThat(event.getSchemaVersion()).isEqualTo(1);
        assertThat(event.getOccurredAt()).isEqualTo(Instant.parse("2026-12-01T10:15:00Z"));
        assertThat(event.getIncidentId()).isEqualTo(INCIDENT_ID);
        assertActor(event, "d2c3b4a5-9687-4e4f-8a21-3b5c7d9e1f22", "OPERATOR");
        assertThat(event.getCorrelationId()).isEqualTo("3a0e5c7b-8d92-4f46-a1ba-7e2f4a6b8d31");

        JsonNode payload = event.getPayload();
        assertThat(payload.fieldNames()).toIterable()
                .containsExactlyInAnyOrder("previousStatus", "newStatus", "reason");
        assertThat(payload.get("previousStatus").asText()).isEqualTo("REPORTED");
        assertThat(payload.get("newStatus").asText()).isEqualTo("REJECTED");
        assertThat(payload.get("reason").asText()).isEqualTo("Outside municipal jurisdiction");
    }

    @Test
    void readsUserAccountCreatedWithoutIncident() throws IOException {
        AuditEventEnvelope event = readEvent(USER_ACCOUNT_CREATED);

        assertThat(event.getEventId()).isEqualTo(UUID.fromString("8b3e4c90-5da6-4e3f-9c74-2f9a0d3b6c03"));
        assertThat(event.getEventType()).isEqualTo(AuditEventTypes.USER_ACCOUNT_CREATED);
        assertThat(event.getSchemaVersion()).isEqualTo(1);
        assertThat(event.getOccurredAt()).isEqualTo(Instant.parse("2026-12-01T11:00:00Z"));
        assertThat(event.getIncidentId()).isNull();
        assertActor(event, "e3d4c5b6-a798-4f50-9b32-4c6d8e0f2a23", "ADMIN");
        assertThat(event.getCorrelationId()).isEqualTo("4b1f6d8c-9ea3-4057-b2cb-8f3a5b7c9e32");

        assertThat(event.getPayload().get("userId").asText()).isEqualTo("f4e5d6c7-b8a9-4061-8c43-5d7e9f1a3b24");
        assertThat(event.getPayload().get("role").asText()).isEqualTo("AUDITOR");
    }

    @Test
    void userAccountCreatedCarriesNoPersonalDataOrCredentials() throws IOException {
        JsonNode payload = readTree(USER_ACCOUNT_CREATED).get("payload");

        // Exact list, so name, email, password, its hash or any other extra field breaks the contract.
        assertThat(payload.fieldNames()).toIterable().containsExactlyInAnyOrder("userId", "role");
    }

    @Test
    void version99OnlyDiffersInSchemaVersion() throws IOException {
        assertThat(readEvent(STATUS_CHANGED_V99).getSchemaVersion()).isEqualTo(99);

        ObjectNode expected = readTree(STATUS_CHANGED);
        expected.put("schemaVersion", 99);
        assertThat(readTree(STATUS_CHANGED_V99)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {INCIDENT_REPORTED, STATUS_CHANGED, STATUS_CHANGED_V99, USER_ACCOUNT_CREATED})
    void occurredAtIsIso8601InUtcAndActorOnlyHasIdAndRole(String contract) throws IOException {
        ObjectNode json = readTree(contract);

        assertThat(json.get("occurredAt").asText()).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z");
        assertThat(json.get("actor").fieldNames()).toIterable().containsExactlyInAnyOrder("actorId", "role");
    }

    @Test
    void ignoresUnknownFields() throws IOException {
        ObjectNode json = readTree(STATUS_CHANGED);
        json.put("futureField", "value");
        ((ObjectNode) json.get("actor")).put("futureField", "value");
        // Spring's ObjectMapper is already lenient; a strict one proves that the classes
        // tolerate unknown fields by themselves.
        ObjectMapper strict = objectMapper.copy()
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

        AuditEventEnvelope event = strict.treeToValue(json, AuditEventEnvelope.class);

        assertThat(event.getEventType()).isEqualTo(AuditEventTypes.INCIDENT_STATUS_CHANGED);
        assertActor(event, "d2c3b4a5-9687-4e4f-8a21-3b5c7d9e1f22", "OPERATOR");
    }

    @Test
    void allowsNullActorAndCorrelationId() throws IOException {
        ObjectNode json = readTree(STATUS_CHANGED);
        json.putNull("actor");
        json.remove("correlationId");

        AuditEventEnvelope event = objectMapper.treeToValue(json, AuditEventEnvelope.class);

        assertThat(event.getActor()).isNull();
        assertThat(event.getCorrelationId()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"IncidentReported", "IncidentStatusChanged", "UserAccountCreated"})
    void knownTypesSupportOnlyVersion1(String eventType) {
        assertThat(AuditEventTypes.isSupported(eventType, 1)).isTrue();
        assertThat(AuditEventTypes.isSupported(eventType, 99)).isFalse();
    }

    @Test
    void unknownTypesSupportOnlyVersion1() {
        assertThat(AuditEventTypes.isSupported("UserRoleChanged", 1)).isTrue();
        assertThat(AuditEventTypes.isSupported("UserRoleChanged", 2)).isFalse();
    }

    @Test
    void missingTypeIsNotSupported() {
        assertThat(AuditEventTypes.isSupported(null, 1)).isFalse();
    }

    private void assertActor(AuditEventEnvelope event, String actorId, String role) {
        assertThat(event.getActor().getActorId()).isEqualTo(UUID.fromString(actorId));
        assertThat(event.getActor().getRole()).isEqualTo(role);
    }

    private AuditEventEnvelope readEvent(String contract) throws IOException {
        try (InputStream json = open(contract)) {
            return objectMapper.readValue(json, AuditEventEnvelope.class);
        }
    }

    private ObjectNode readTree(String contract) throws IOException {
        try (InputStream json = open(contract)) {
            return (ObjectNode) objectMapper.readTree(json);
        }
    }

    private InputStream open(String contract) throws IOException {
        return new ClassPathResource("contracts/" + contract).getInputStream();
    }
}

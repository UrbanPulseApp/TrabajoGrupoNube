package com.urbanpulse.audit.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanpulse.audit.domain.AuditEventEnvelope;
import com.urbanpulse.audit.domain.EventActor;
import com.urbanpulse.audit.security.TokenClaims;
import com.urbanpulse.audit.service.AuditEventIngestionService;
import com.urbanpulse.audit.service.IngestionResult;
import com.urbanpulse.audit.support.AbstractIntegrationTest;
import com.urbanpulse.audit.support.TestTokenKeys;
import com.urbanpulse.audit.tracing.RequestId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Query API of the audit log with real signed tokens. audit_app cannot delete events, so nothing is
// cleaned up: every test uses random ids and only looks at its own events.
@AutoConfigureMockMvc
class AuditControllerTest extends AbstractIntegrationTest {

    private static final String EVENTS_URL = "/api/audit/events";
    private static final String HISTORY_URL = "/api/audit/incidents/{incidentId}/history";
    private static final Instant NOON = Instant.parse("2026-12-01T12:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuditEventIngestionService ingestionService;

    @Autowired
    private ObjectMapper objectMapper;

    private final UUID incidentId = UUID.randomUUID();

    @DynamicPropertySource
    static void registerTokenKey(DynamicPropertyRegistry registry) {
        registry.add("urbanpulse.security.tokens.public-key",
                () -> TestTokenKeys.publicKeyBase64(TestTokenKeys.MONOLITH));
    }

    @Test
    void returnsEveryFieldWithThePayloadAsJson() throws Exception {
        UUID actorId = UUID.randomUUID();
        AuditEventEnvelope event = event("IncidentStatusChanged", incidentId, actorId, "OPERATOR", NOON);
        event.setCorrelationId("trace-audit");
        event.setPayload(objectMapper.readTree(
                "{\"previousStatus\":\"REPORTED\",\"newStatus\":\"VALIDATED\",\"nested\":{\"count\":2}}"));
        store(event);

        mockMvc.perform(get(EVENTS_URL).param("incidentId", incidentId.toString()).with(role("AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].length()").value(10))
                .andExpect(jsonPath("$.content[0].eventId").value(event.getEventId().toString()))
                .andExpect(jsonPath("$.content[0].eventType").value("IncidentStatusChanged"))
                .andExpect(jsonPath("$.content[0].schemaVersion").value(1))
                .andExpect(jsonPath("$.content[0].incidentId").value(incidentId.toString()))
                .andExpect(jsonPath("$.content[0].actorId").value(actorId.toString()))
                .andExpect(jsonPath("$.content[0].actorRole").value("OPERATOR"))
                .andExpect(jsonPath("$.content[0].occurredAt").value("2026-12-01T12:00:00Z"))
                .andExpect(jsonPath("$.content[0].receivedAt").isNotEmpty())
                .andExpect(jsonPath("$.content[0].correlationId").value("trace-audit"))
                .andExpect(jsonPath("$.content[0].payload.newStatus").value("VALIDATED"))
                .andExpect(jsonPath("$.content[0].payload.nested.count").value(2));
    }

    @Test
    void returnsNullForTheOptionalFieldsOfTheEvent() throws Exception {
        String type = uniqueType();
        AuditEventEnvelope event = event(type, null, null, null, NOON);
        event.setActor(null);
        store(event);

        mockMvc.perform(get(EVENTS_URL).param("type", type).with(role("AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].incidentId").value(nullValue()))
                .andExpect(jsonPath("$.content[0].actorId").value(nullValue()))
                .andExpect(jsonPath("$.content[0].actorRole").value(nullValue()))
                .andExpect(jsonPath("$.content[0].correlationId").value(nullValue()));
    }

    @Test
    void filtersByType() throws Exception {
        String type = uniqueType();
        UUID matching = store(event(type, incidentId, UUID.randomUUID(), "OPERATOR", NOON));
        store(event(uniqueType(), incidentId, UUID.randomUUID(), "OPERATOR", NOON));

        assertThat(findEventIds("type", type)).containsExactly(matching);
    }

    @Test
    void filtersByActor() throws Exception {
        UUID actorId = UUID.randomUUID();
        UUID matching = store(event(uniqueType(), incidentId, actorId, "OPERATOR", NOON));
        store(event(uniqueType(), incidentId, UUID.randomUUID(), "OPERATOR", NOON));

        assertThat(findEventIds("actorId", actorId.toString())).containsExactly(matching);
    }

    // Roles are shared by every test, so the incident narrows the search to the events of this one.
    @Test
    void filtersByRole() throws Exception {
        UUID matching = store(event(uniqueType(), incidentId, UUID.randomUUID(), "TECHNICIAN", NOON));
        store(event(uniqueType(), incidentId, UUID.randomUUID(), "OPERATOR", NOON));

        assertThat(findEventIds("incidentId", incidentId.toString(), "role", "TECHNICIAN"))
                .containsExactly(matching);
    }

    @Test
    void filtersByIncident() throws Exception {
        String type = uniqueType();
        UUID matching = store(event(type, incidentId, UUID.randomUUID(), "OPERATOR", NOON));
        store(event(type, UUID.randomUUID(), UUID.randomUUID(), "OPERATOR", NOON));

        assertThat(findEventIds("incidentId", incidentId.toString())).containsExactly(matching);
    }

    @Test
    void filtersByDateRangeIncludingBothEnds() throws Exception {
        UUID before = storeAt(NOON.minusSeconds(1));
        UUID first = storeAt(NOON);
        UUID last = storeAt(NOON.plusSeconds(60));
        UUID after = storeAt(NOON.plusSeconds(61));
        String incident = incidentId.toString();
        String from = "2026-12-01T12:00:00Z";
        // Same instant as 12:01:00Z.
        String to = "2026-12-01T13:01:00+01:00";

        assertThat(findEventIds("incidentId", incident, "from", from)).containsExactly(after, last, first);
        assertThat(findEventIds("incidentId", incident, "to", to)).containsExactly(last, first, before);
        assertThat(findEventIds("incidentId", incident, "from", from, "to", to)).containsExactly(last, first);
        assertThat(findEventIds("incidentId", incident, "from", from, "to", from)).containsExactly(first);
    }

    @Test
    void combinesFilters() throws Exception {
        String type = uniqueType();
        UUID actorId = UUID.randomUUID();
        UUID matching = store(event(type, incidentId, actorId, "OPERATOR", NOON));
        store(event(type, incidentId, UUID.randomUUID(), "OPERATOR", NOON));
        store(event(uniqueType(), incidentId, actorId, "OPERATOR", NOON));

        assertThat(findEventIds("type", type, "actorId", actorId.toString())).containsExactly(matching);
    }

    @Test
    void emptyParametersDoNotFilter() throws Exception {
        UUID eventId = storeAt(NOON);

        assertThat(findEventIds("incidentId", incidentId.toString(),
                "type", "", "role", "", "actorId", "", "from", "", "to", "")).containsExactly(eventId);
    }

    @Test
    void paginatesWithoutRepeatingOrSkippingEventsThatShareOccurredAt() throws Exception {
        List<UUID> tied = Stream.generate(() -> storeAt(NOON)).limit(5).collect(Collectors.toList());
        UUID newest = storeAt(NOON.plusSeconds(1));
        UUID oldest = storeAt(NOON.minusSeconds(1));

        List<UUID> expected = new ArrayList<>();
        expected.add(newest);
        // PostgreSQL compares uuids byte by byte, like their text; UUID.compareTo is signed.
        tied.stream().sorted(Comparator.comparing(UUID::toString)).forEach(expected::add);
        expected.add(oldest);

        for (String url : List.of(EVENTS_URL + "?incidentId={incidentId}", HISTORY_URL)) {
            List<UUID> found = new ArrayList<>();
            for (int page = 0; page < 3; page++) {
                JsonNode body = body(mockMvc.perform(get(url, incidentId)
                        .param("page", String.valueOf(page)).param("size", "3").with(role("AUDITOR"))));
                assertThat(body.get("number").asInt()).isEqualTo(page);
                assertThat(body.get("size").asInt()).isEqualTo(3);
                assertThat(body.get("totalElements").asInt()).isEqualTo(7);
                assertThat(body.get("totalPages").asInt()).isEqualTo(3);
                assertThat(body.get("last").asBoolean()).isEqualTo(page == 2);
                found.addAll(eventIds(body));
            }
            assertThat(found).as(url).containsExactlyElementsOf(expected);
        }
    }

    @Test
    void returnsTwentyEventsByDefault() throws Exception {
        Stream.generate(() -> storeAt(NOON)).limit(21).forEach(eventId -> { });

        mockMvc.perform(get(HISTORY_URL, incidentId).with(role("AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.number").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.content.length()").value(20))
                .andExpect(jsonPath("$.totalElements").value(21));
    }

    @Test
    void historyOnlyReturnsTheEventsOfTheIncident() throws Exception {
        UUID reported = storeAt(NOON);
        UUID validated = storeAt(NOON.plusSeconds(60));
        store(event(uniqueType(), UUID.randomUUID(), UUID.randomUUID(), "OPERATOR", NOON));

        assertThat(eventIds(body(mockMvc.perform(get(HISTORY_URL, incidentId).with(role("AUDITOR"))))))
                .containsExactly(validated, reported);
    }

    @Test
    void historyOfAnUnknownIncidentIsEmpty() throws Exception {
        mockMvc.perform(get(HISTORY_URL, incidentId).with(role("AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void responsesMustNotBeStored() throws Exception {
        for (String url : List.of(EVENTS_URL, historyUrl())) {
            mockMvc.perform(get(url).with(role("AUDITOR")))
                    .andExpect(status().isOk())
                    .andExpect(header().stringValues(HttpHeaders.CACHE_CONTROL, "no-store"));
        }
    }

    @ParameterizedTest
    @CsvSource({"size,500", "size,101", "size,0", "page,-1", "page,abc"})
    void rejectsPagesOutOfRange(String parameter, String value) throws Exception {
        for (String url : List.of(EVENTS_URL, historyUrl())) {
            expectBadRequest(url + "?" + parameter + "=" + value);
        }
    }

    @Test
    void acceptsTheMaximumSize() throws Exception {
        mockMvc.perform(get(HISTORY_URL, incidentId).param("size", "100").with(role("AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(100));
    }

    @Test
    void rejectsFromAfterTo() throws Exception {
        expectBadRequest(EVENTS_URL + "?from=2026-12-01T12:00:01Z&to=2026-12-01T12:00:00Z")
                .andExpect(jsonPath("$.detail").value(containsString("from")));
    }

    // Without an offset the instant would be ambiguous.
    @ParameterizedTest
    @ValueSource(strings = {"yesterday", "2026-12-01", "2026-12-01T12:00:00"})
    void rejectsInvalidDates(String value) throws Exception {
        expectBadRequest(EVENTS_URL + "?from=" + value);
        expectBadRequest(EVENTS_URL + "?to=" + value);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            EVENTS_URL + "?incidentId=not-a-uuid",
            EVENTS_URL + "?actorId=not-a-uuid",
            "/api/audit/incidents/not-a-uuid/history"})
    void rejectsInvalidUuids(String url) throws Exception {
        expectBadRequest(url);
    }

    @Test
    void requiresAuthentication() throws Exception {
        for (String url : List.of(EVENTS_URL, historyUrl())) {
            mockMvc.perform(get(url))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        }
    }

    @Test
    void forbidsCitizens() throws Exception {
        for (String url : List.of(EVENTS_URL, historyUrl())) {
            mockMvc.perform(get(url).with(role("CITIZEN")))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"AUDITOR", "ADMIN"})
    void allowsAuditorAndAdmin(String role) throws Exception {
        for (String url : List.of(EVENTS_URL, historyUrl())) {
            mockMvc.perform(get(url).with(role(role))).andExpect(status().isOk());
        }
    }

    private ResultActions expectBadRequest(String url) throws Exception {
        return mockMvc.perform(get(url).header(RequestId.HEADER, "trace-400").with(role("AUDITOR")))
                .andExpect(status().isBadRequest())
                .andExpect(header().stringValues(RequestId.HEADER, "trace-400"))
                .andExpect(jsonPath("$.type").value("https://api.urbanpulse.com/problems/bad_request"))
                .andExpect(jsonPath("$.title").value("Invalid request"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.detail").isNotEmpty())
                .andExpect(jsonPath("$.instance").value(url.split("\\?")[0]))
                .andExpect(jsonPath("$.requestId").value("trace-400"));
    }

    private String historyUrl() {
        return "/api/audit/incidents/" + incidentId + "/history";
    }

    // Names and values of the query parameters, alternated.
    private List<UUID> findEventIds(String... parameters) throws Exception {
        MockHttpServletRequestBuilder request = get(EVENTS_URL).with(role("AUDITOR"));
        for (int i = 0; i < parameters.length; i += 2) {
            request.param(parameters[i], parameters[i + 1]);
        }
        JsonNode body = body(mockMvc.perform(request));
        List<UUID> eventIds = eventIds(body);
        assertThat(body.get("totalElements").asInt()).isEqualTo(eventIds.size());
        return eventIds;
    }

    private JsonNode body(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private static List<UUID> eventIds(JsonNode body) {
        List<UUID> eventIds = new ArrayList<>();
        body.get("content").forEach(event -> eventIds.add(UUID.fromString(event.get("eventId").asText())));
        return eventIds;
    }

    private UUID storeAt(Instant occurredAt) {
        return store(event(uniqueType(), incidentId, UUID.randomUUID(), "OPERATOR", occurredAt));
    }

    private UUID store(AuditEventEnvelope event) {
        assertThat(ingestionService.ingest(event)).isEqualTo(IngestionResult.STORED);
        return event.getEventId();
    }

    // Unknown types are stored too, so a random one isolates the events of a test.
    private static String uniqueType() {
        return "TestEvent-" + UUID.randomUUID();
    }

    private AuditEventEnvelope event(String type, UUID incidentId, UUID actorId, String role, Instant occurredAt) {
        AuditEventEnvelope event = new AuditEventEnvelope();
        event.setEventId(UUID.randomUUID());
        event.setEventType(type);
        event.setSchemaVersion(1);
        event.setIncidentId(incidentId);
        event.setActor(new EventActor(actorId, role));
        event.setOccurredAt(occurredAt);
        event.setPayload(objectMapper.createObjectNode());
        return event;
    }

    // Same claims as the user tokens issued by the monolith.
    private static RequestPostProcessor role(String role) {
        Instant now = Instant.now();
        String token = TestTokenKeys.sign(TestTokenKeys.MONOLITH, JwtClaimsSet.builder()
                .issuer(TokenClaims.ISSUER)
                .audience(Collections.singletonList(TokenClaims.AUDIENCE_AUDIT))
                .subject(UUID.randomUUID().toString())
                .id(UUID.randomUUID().toString())
                .issuedAt(now)
                .expiresAt(now.plusSeconds(300))
                .claim(TokenClaims.ROLE, role)
                .build());
        return request -> {
            request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token);
            return request;
        };
    }
}

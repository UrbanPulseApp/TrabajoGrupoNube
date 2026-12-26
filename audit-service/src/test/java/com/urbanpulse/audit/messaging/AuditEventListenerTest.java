package com.urbanpulse.audit.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.urbanpulse.audit.service.AuditEventIngestionService;
import com.urbanpulse.audit.service.IngestionResult;
import com.urbanpulse.audit.tracing.RequestId;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MockClock;
import io.micrometer.core.instrument.simple.SimpleConfig;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.transaction.CannotCreateTransactionException;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// Unit test of the logging context and of the metrics, with a manual clock: no broker, no database.
class AuditEventListenerTest {

    private final AuditEventIngestionService ingestionService = mock(AuditEventIngestionService.class);
    private final MockClock clock = new MockClock();
    private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry(SimpleConfig.DEFAULT, clock);
    private final Map<String, String> mdcDuringIngestion = new HashMap<>();

    private AuditEventListener listener;

    @BeforeEach
    void setUp() {
        MDC.clear();
        listener = new AuditEventListener(new ObjectMapper().registerModule(new JavaTimeModule()),
                ingestionService, new AuditEventMetrics(meterRegistry));
    }

    @Test
    void exposesIdentifiersInMdcOnlyWhileProcessingTheMessage() throws IOException {
        when(ingestionService.ingest(any())).thenAnswer(invocation -> {
            mdcDuringIngestion.putAll(MDC.getCopyOfContextMap());
            return IngestionResult.STORED;
        });

        listener.onEvent(incidentReported());

        assertThat(mdcDuringIngestion)
                .containsEntry(RequestId.MDC_KEY, "2f9d4b6a-7c81-4e35-b0a9-6d1e3f5a7c30")
                .containsEntry("eventId", "6f1c2a7e-3b84-4c1d-9a52-0d7e8b1f4a01")
                .containsEntry("incidentId", "a3d5c7e9-1f2b-4a6c-8e0d-5b7f9a1c3e10");
        assertMdcIsClean();
    }

    @Test
    void databaseFailurePropagatesWithoutCountingAndCleansMdc() throws IOException {
        CannotCreateTransactionException failure = new CannotCreateTransactionException("database down");
        when(ingestionService.ingest(any())).thenThrow(failure);
        Message message = incidentReported();

        assertThatThrownBy(() -> listener.onEvent(message)).isSameAs(failure);

        assertThat(meterRegistry.getMeters()).noneMatch(Counter.class::isInstance);
        assertThat(lastReceivedAge()).isNaN();
        assertMdcIsClean();
    }

    @Test
    void lastReceivedAgeCountsTheSecondsSinceTheLastStoredEvent() throws IOException {
        when(ingestionService.ingest(any())).thenReturn(IngestionResult.STORED);
        assertThat(lastReceivedAge()).isNaN();

        listener.onEvent(incidentReported());
        assertThat(lastReceivedAge()).isZero();

        clock.add(Duration.ofSeconds(90));
        assertThat(lastReceivedAge()).isEqualTo(90);

        listener.onEvent(incidentReported());
        assertThat(lastReceivedAge()).isZero();
    }

    @Test
    void duplicatesDoNotResetTheLastReceivedAge() throws IOException {
        when(ingestionService.ingest(any())).thenReturn(IngestionResult.STORED, IngestionResult.DUPLICATE);
        listener.onEvent(incidentReported());
        clock.add(Duration.ofSeconds(90));

        listener.onEvent(incidentReported());

        assertThat(lastReceivedAge()).isEqualTo(90);
    }

    private double lastReceivedAge() {
        return meterRegistry.get(AuditEventMetrics.LAST_RECEIVED_AGE).gauge().value();
    }

    private void assertMdcIsClean() {
        assertThat(MDC.get(RequestId.MDC_KEY)).isNull();
        assertThat(MDC.get("eventId")).isNull();
        assertThat(MDC.get("incidentId")).isNull();
    }

    private Message incidentReported() throws IOException {
        try (InputStream json = new ClassPathResource("contracts/incident-reported-v1.json").getInputStream()) {
            return new Message(json.readAllBytes(), new MessageProperties());
        }
    }
}

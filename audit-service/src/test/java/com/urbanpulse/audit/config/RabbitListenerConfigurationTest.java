package com.urbanpulse.audit.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanpulse.audit.messaging.AuditEventMetrics;
import com.urbanpulse.audit.messaging.AuditMessageRecoverer;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.ImmediateRequeueAmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.support.ListenerExecutionFailedException;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.retry.backoff.BackOffContext;
import org.springframework.retry.backoff.ExponentialRandomBackOffPolicy;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.transaction.CannotCreateTransactionException;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

// Unit test of the retry policy: which failures are retried, how many times and with what wait.
class RabbitListenerConfigurationTest {

    private final Message message = new Message(
            "{\"eventType\":\"IncidentReported\"}".getBytes(StandardCharsets.UTF_8), new MessageProperties());
    private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
    private final AuditMessageRecoverer recoverer = new AuditMessageRecoverer(
            RabbitListenerConfiguration.transientFailures(), new ObjectMapper(), new AuditEventMetrics(meterRegistry));

    static Stream<Exception> transientFailures() {
        return Stream.of(new CannotCreateTransactionException("no connection"),
                new CannotGetJdbcConnectionException("no connection"),
                new DataAccessResourceFailureException("connection lost"),
                new CannotAcquireLockException("deadlock"));
    }

    static Stream<Exception> permanentFailures() {
        return Stream.of(new AmqpRejectAndDontRequeueException("poison message"),
                new DataIntegrityViolationException("value too long"),
                new IllegalStateException("bug"));
    }

    @ParameterizedTest
    @MethodSource("transientFailures")
    void transientFailuresAreRetriedAndThenRequeued(Exception failure) {
        assertThat(countAttempts(failure)).isEqualTo(5);

        assertThatThrownBy(() -> recoverer.recover(message, wrap(failure)))
                .isInstanceOf(ImmediateRequeueAmqpException.class);
        assertThat(meterRegistry.getMeters()).noneMatch(Counter.class::isInstance);
    }

    @ParameterizedTest
    @MethodSource("permanentFailures")
    void permanentFailuresAreRejectedWithoutRetrying(Exception failure) {
        assertThat(countAttempts(failure)).isEqualTo(1);

        assertThatThrownBy(() -> recoverer.recover(message, wrap(failure)))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThat(meterRegistry.get(AuditEventMetrics.DEAD_LETTERED)
                .tag(AuditEventMetrics.EVENT_TYPE_TAG, "IncidentReported").counter().count()).isEqualTo(1);
    }

    @Test
    void waitsGrowExponentiallyWithJitterOf25Percent() {
        double[] centers = {1000, 1667, 2778, 4630};
        List<Long> firstWaits = new ArrayList<>();

        for (int run = 0; run < 200; run++) {
            List<Long> waits = new ArrayList<>();
            ExponentialRandomBackOffPolicy policy = RabbitListenerConfiguration.backOffPolicy();
            policy.setSleeper(waits::add);
            BackOffContext context = policy.start(null);
            for (double ignored : centers) {
                policy.backOff(context);
            }
            for (int i = 0; i < centers.length; i++) {
                // 5 ms of tolerance for the rounding to whole milliseconds.
                assertThat(waits.get(i).doubleValue()).isCloseTo(centers[i], within(centers[i] * 0.25 + 5));
            }
            firstWaits.add(waits.get(0));
        }

        assertThat(firstWaits.stream().distinct().count()).as("different first waits").isGreaterThan(1);
    }

    private int countAttempts(Exception failure) {
        RetryTemplate retryTemplate = new RetryTemplate();
        retryTemplate.setRetryPolicy(RabbitListenerConfiguration.retryPolicy());
        AtomicInteger attempts = new AtomicInteger();
        assertThatThrownBy(() -> retryTemplate.execute(context -> {
            attempts.incrementAndGet();
            throw wrap(failure);
        })).isInstanceOf(ListenerExecutionFailedException.class);
        return attempts.get();
    }

    // The listener container wraps every exception thrown by the listener.
    private ListenerExecutionFailedException wrap(Exception failure) {
        return new ListenerExecutionFailedException("Listener threw exception", failure, message);
    }
}

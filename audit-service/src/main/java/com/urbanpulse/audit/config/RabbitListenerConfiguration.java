package com.urbanpulse.audit.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanpulse.audit.messaging.AuditEventMetrics;
import com.urbanpulse.audit.messaging.AuditMessageRecoverer;
import org.springframework.amqp.rabbit.config.RetryInterceptorBuilder;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.boot.autoconfigure.amqp.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.classify.BinaryExceptionClassifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.retry.RetryPolicy;
import org.springframework.retry.backoff.ExponentialRandomBackOffPolicy;
import org.springframework.retry.policy.SimpleRetryPolicy;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionSystemException;

import java.util.Map;

// Error handling of the audit consumer (ADR-22, ADR-35). The retry policy takes three decisions:
//
// 1. Which failures are retried: only transient database failures. A poison message (malformed
//    JSON, missing fields, unsupported version) or any unexpected error would fail again in the
//    same way, so it goes straight to the dead letter queue. Retrying is safe because the
//    ingestion is idempotent by eventId.
// 2. How many times: 5 attempts in total. It covers short failures (a restart, a connection drop)
//    without blocking the consumer thread for long. After that the message is requeued, never
//    dead-lettered: the event is valid and must be stored when the database is back.
// 3. How long it waits: exponentially longer, so a recovering database is not flooded, and with
//    +-25 % of jitter, so several consumers do not retry at the same instant.
@Configuration
public class RabbitListenerConfiguration {

    static final int MAX_ATTEMPTS = 5;

    private static final double FIRST_WAIT_MILLIS = 1000;
    private static final double JITTER = 0.25;
    private static final long MAX_WAIT_MILLIS = 10_000;

    // Connection or transaction that cannot be opened or is lost halfway, deadlocks and timeouts.
    private static final Map<Class<? extends Throwable>, Boolean> TRANSIENT_FAILURES = Map.of(
            CannotCreateTransactionException.class, true,
            TransactionSystemException.class, true,
            DataAccessResourceFailureException.class, true,
            RecoverableDataAccessException.class, true,
            TransientDataAccessException.class, true);

    // Replaces Spring Boot's factory of the same name, but keeps applying to it every
    // spring.rabbitmq.listener.simple.* property.
    @Bean
    public SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory(
            SimpleRabbitListenerContainerFactoryConfigurer configurer, ConnectionFactory connectionFactory,
            ObjectMapper objectMapper, AuditEventMetrics metrics) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        configurer.configure(factory, connectionFactory);

        MessageRecoverer recoverer = new AuditMessageRecoverer(transientFailures(), objectMapper, metrics);
        // Stateless: the retries happen in memory, on the consumer thread, without redelivery.
        factory.setAdviceChain(RetryInterceptorBuilder.stateless()
                .retryPolicy(retryPolicy())
                .backOffPolicy(backOffPolicy())
                .recoverer(recoverer)
                .build());
        return factory;
    }

    // Looks at the causes too, because the container wraps the exceptions of the listener.
    static BinaryExceptionClassifier transientFailures() {
        return new BinaryExceptionClassifier(TRANSIENT_FAILURES, false, true);
    }

    static RetryPolicy retryPolicy() {
        return new SimpleRetryPolicy(MAX_ATTEMPTS, transientFailures());
    }

    // ExponentialRandomBackOffPolicy multiplies each wait by a random factor between 1 and the
    // multiplier, so the multiplier sets both the growth and the jitter. These values give +-25 %
    // around 1 s, 1.7 s, 2.8 s and 4.6 s. The maximum only matters if MAX_ATTEMPTS is raised.
    static ExponentialRandomBackOffPolicy backOffPolicy() {
        ExponentialRandomBackOffPolicy policy = new ExponentialRandomBackOffPolicy();
        policy.setInitialInterval((long) (FIRST_WAIT_MILLIS * (1 - JITTER)));
        policy.setMultiplier((1 + JITTER) / (1 - JITTER));
        policy.setMaxInterval(MAX_WAIT_MILLIS);
        return policy;
    }
}

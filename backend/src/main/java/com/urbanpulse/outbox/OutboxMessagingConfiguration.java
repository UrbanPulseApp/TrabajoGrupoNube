package com.urbanpulse.outbox;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Durable topic exchanges of the domain events (ADR-16, ADR-35). Spring declares them when the first
 * broker connection opens. audit-service declares the same ones: it is idempotent while both sides
 * use the same type and durability, and it lets either service start first.
 */
@Configuration
public class OutboxMessagingConfiguration {

    @Bean
    public TopicExchange incidentEventsExchange() {
        return new TopicExchange(AuditEventTypes.INCIDENT_EVENTS_EXCHANGE, true, false);
    }

    @Bean
    public TopicExchange userEventsExchange() {
        return new TopicExchange(AuditEventTypes.USER_EVENTS_EXCHANGE, true, false);
    }
}

package com.urbanpulse.audit.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// Durable subscriptions of the audit service to the domain events, each one with its own dead
// letter queue (ADR-16, ADR-35). Spring declares them when the first broker connection opens.
@Configuration
@EnableConfigurationProperties(AuditMessagingProperties.class)
public class RabbitTopologyConfiguration {

    // The audit service stores every event, whatever its routing key.
    private static final String ALL_EVENTS = "#";

    private final AuditMessagingProperties properties;

    public RabbitTopologyConfiguration(AuditMessagingProperties properties) {
        this.properties = properties;
    }

    // Topic exchanges published by the monolith (#115), which declares them too. Declaring an
    // exchange twice is idempotent as long as both sides use the same type and durability, and it
    // lets either service start first.
    @Bean
    public TopicExchange incidentEventsExchange() {
        return new TopicExchange(properties.getIncidentExchange(), true, false);
    }

    @Bean
    public TopicExchange userEventsExchange() {
        return new TopicExchange(properties.getUserExchange(), true, false);
    }

    @Bean
    public DirectExchange auditDeadLetterExchange() {
        return new DirectExchange(properties.getDeadLetterExchange(), true, false);
    }

    // Main queues: RabbitMQ keeps the events while the audit service is down.
    @Bean
    public Queue incidentEventsQueue() {
        return subscriptionQueue(properties.getIncidentQueue(), properties.getIncidentDeadLetterQueue());
    }

    @Bean
    public Queue userEventsQueue() {
        return subscriptionQueue(properties.getUserQueue(), properties.getUserDeadLetterQueue());
    }

    @Bean
    public Binding incidentEventsBinding() {
        return BindingBuilder.bind(incidentEventsQueue()).to(incidentEventsExchange()).with(ALL_EVENTS);
    }

    @Bean
    public Binding userEventsBinding() {
        return BindingBuilder.bind(userEventsQueue()).to(userEventsExchange()).with(ALL_EVENTS);
    }

    // Dead letter queues: rejected messages wait here without blocking the main queue.
    @Bean
    public Queue incidentEventsDeadLetterQueue() {
        return QueueBuilder.durable(properties.getIncidentDeadLetterQueue()).build();
    }

    @Bean
    public Queue userEventsDeadLetterQueue() {
        return QueueBuilder.durable(properties.getUserDeadLetterQueue()).build();
    }

    @Bean
    public Binding incidentEventsDeadLetterBinding() {
        return BindingBuilder.bind(incidentEventsDeadLetterQueue()).to(auditDeadLetterExchange())
                .with(properties.getIncidentDeadLetterQueue());
    }

    @Bean
    public Binding userEventsDeadLetterBinding() {
        return BindingBuilder.bind(userEventsDeadLetterQueue()).to(auditDeadLetterExchange())
                .with(properties.getUserDeadLetterQueue());
    }

    private Queue subscriptionQueue(String name, String deadLetterQueue) {
        return QueueBuilder.durable(name)
                .deadLetterExchange(properties.getDeadLetterExchange())
                .deadLetterRoutingKey(deadLetterQueue)
                .build();
    }
}

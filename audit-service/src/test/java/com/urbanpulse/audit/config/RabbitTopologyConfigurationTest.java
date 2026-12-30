package com.urbanpulse.audit.config;

import com.rabbitmq.client.GetResponse;
import com.urbanpulse.audit.support.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

// Verifies the audit topology on a real broker (ADR-35). Names are written literally because
// they are a contract with the monolith and with the broker's existing queues.
class RabbitTopologyConfigurationTest extends AbstractIntegrationTest {

    private static final long TIMEOUT_MILLIS = 5000;

    @Autowired
    private ConnectionFactory connectionFactory;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    private RabbitAdmin rabbitAdmin;

    @BeforeEach
    void setUp() {
        // Used only to inspect the broker: the topology is declared by the application context.
        rabbitAdmin = new RabbitAdmin(connectionFactory);
    }

    @ParameterizedTest
    @ValueSource(strings = {"audit.incident-events", "audit.user-events",
            "audit.incident-events.dlq", "audit.user-events.dlq"})
    void queueExists(String queue) {
        assertThat(rabbitAdmin.getQueueProperties(queue)).isNotNull();
    }

    // RabbitMQ rejects a redeclaration whose type, durability or arguments differ from the
    // existing ones, so these calls fail if the real topology is not the expected one.
    @Test
    void topologyIsDurableAndHasTheExpectedArguments() {
        rabbitTemplate.execute(channel -> {
            channel.exchangeDeclare("urbanpulse.incident-events", "topic", true);
            channel.exchangeDeclare("urbanpulse.user-events", "topic", true);
            channel.exchangeDeclare("audit.dlx", "direct", true);
            channel.queueDeclare("audit.incident-events", true, false, false, Map.of(
                    "x-dead-letter-exchange", "audit.dlx",
                    "x-dead-letter-routing-key", "audit.incident-events.dlq"));
            channel.queueDeclare("audit.user-events", true, false, false, Map.of(
                    "x-dead-letter-exchange", "audit.dlx",
                    "x-dead-letter-routing-key", "audit.user-events.dlq"));
            channel.queueDeclare("audit.incident-events.dlq", true, false, false, null);
            channel.queueDeclare("audit.user-events.dlq", true, false, false, null);
            return null;
        });
    }

    @ParameterizedTest
    @CsvSource({
            "urbanpulse.incident-events, IncidentStatusChanged, audit.incident-events, audit.incident-events.dlq",
            "urbanpulse.user-events, UserAccountCreated, audit.user-events, audit.user-events.dlq"})
    void rejectedEventEndsInItsDeadLetterQueue(String exchange, String routingKey, String queue,
                                               String deadLetterQueue) {
        rabbitAdmin.purgeQueue(queue, false);
        rabbitAdmin.purgeQueue(deadLetterQueue, false);
        String body = "event for " + queue;

        rabbitTemplate.convertAndSend(exchange, routingKey, body);
        rejectNextMessage(queue);

        Message deadLetter = rabbitTemplate.receive(deadLetterQueue, TIMEOUT_MILLIS);
        assertThat(deadLetter).isNotNull();
        assertThat(new String(deadLetter.getBody(), StandardCharsets.UTF_8)).isEqualTo(body);
    }

    private void rejectNextMessage(String queue) {
        Boolean rejected = rabbitTemplate.execute(channel -> {
            long deadline = System.currentTimeMillis() + TIMEOUT_MILLIS;
            while (System.currentTimeMillis() < deadline) {
                GetResponse response = channel.basicGet(queue, false);
                if (response != null) {
                    channel.basicReject(response.getEnvelope().getDeliveryTag(), false);
                    return true;
                }
                Thread.sleep(50);
            }
            return false;
        });
        assertThat(rejected).as("message routed to %s", queue).isTrue();
    }
}

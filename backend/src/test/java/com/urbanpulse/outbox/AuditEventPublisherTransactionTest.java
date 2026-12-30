package com.urbanpulse.outbox;

import com.urbanpulse.entity.OutboxEvent;
import com.urbanpulse.entity.User;
import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.enums.Role;
import com.urbanpulse.repository.OutboxEventRepository;
import com.urbanpulse.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The event belongs to the transaction of the change (ADR-35). The test is not transactional because
 * it checks what is left after each transaction, so it empties the outbox of the test schema.
 */
@SpringBootTest
@ActiveProfiles("test")
class AuditEventPublisherTransactionTest {

    private static final IncidentReportedPayload PAYLOAD =
            new IncidentReportedPayload("STREET", 36.7185, -4.4205, IncidentStatus.REPORTED);

    @Autowired
    private AuditEventPublisher publisher;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
        jdbcTemplate.update("DELETE FROM urbanpulse_test.outbox_events");
    }

    @Test
    void shouldFailWithoutAnOpenTransaction() {
        assertThatThrownBy(() -> publisher.record(AuditEventTypes.INCIDENT_REPORTED, UUID.randomUUID(), PAYLOAD))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThat(outboxEventRepository.count()).isZero();
    }

    @Test
    void shouldStoreTheEventWhenTheTransactionCommits() {
        UUID incidentId = UUID.randomUUID();

        new TransactionTemplate(transactionManager).executeWithoutResult(status ->
                publisher.record(AuditEventTypes.INCIDENT_REPORTED, incidentId, PAYLOAD));

        assertThat(jdbcTemplate.queryForList(
                "SELECT payload ->> 'incidentId' FROM outbox_events WHERE published_at IS NULL", String.class))
                .containsExactly(incidentId.toString());
    }

    @Test
    void shouldDiscardTheEventWhenTheTransactionRollsBack() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            publisher.record(AuditEventTypes.INCIDENT_REPORTED, UUID.randomUUID(), PAYLOAD);
            assertThat(outboxEventRepository.count()).isEqualTo(1);
            status.setRollbackOnly();
        });

        assertThat(outboxEventRepository.count()).isZero();
    }

    @Test
    void shouldIdentifyTheUserWithoutPersonalData() {
        String email = "outbox." + UUID.randomUUID() + "@urbanpulse.test";
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            User user = new User();
            user.setName("Vecina Auditada");
            user.setEmail(email);
            user.setPassword("stored-password-hash");
            user.setRole(Role.CITIZEN);
            UUID userId = userRepository.save(user).getId();
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                    email, "typed-password", AuthorityUtils.createAuthorityList("ROLE_CITIZEN")));

            publisher.record(AuditEventTypes.INCIDENT_REPORTED, UUID.randomUUID(), PAYLOAD);

            List<OutboxEvent> events = outboxEventRepository.findAll();
            assertThat(events).hasSize(1);
            assertThat(events.get(0).getPayload())
                    .contains(userId.toString(), "CITIZEN")
                    .doesNotContain(email, "Vecina Auditada", "stored-password-hash", "typed-password");
            // The user is only needed inside this transaction.
            status.setRollbackOnly();
        });
    }
}

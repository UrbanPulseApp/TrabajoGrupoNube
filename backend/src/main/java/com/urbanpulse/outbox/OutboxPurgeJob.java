package com.urbanpulse.outbox;

import com.urbanpulse.repository.OutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

/**
 * Deletes the outbox events published long ago, so the table does not grow without limit (ADR-35).
 * Pending events are never deleted, however old they are: audit-service has not received them yet.
 */
@Component
public class OutboxPurgeJob {

    private static final Logger log = LoggerFactory.getLogger(OutboxPurgeJob.class);

    private final OutboxEventRepository outboxEventRepository;
    private final Duration retention;

    public OutboxPurgeJob(OutboxEventRepository outboxEventRepository,
                          @Value("${urbanpulse.outbox.retention-days:7}") long retentionDays) {
        this.outboxEventRepository = outboxEventRepository;
        this.retention = Duration.ofDays(retentionDays);
    }

    @Scheduled(cron = "${urbanpulse.outbox.purge.cron:0 30 3 * * *}")
    @Transactional
    public void purgePublished() {
        int deleted = outboxEventRepository.deletePublishedBefore(Instant.now().minus(retention));
        if (deleted > 0) {
            log.info("Outbox purge: {} events published more than {} days ago deleted", deleted, retention.toDays());
        }
    }
}

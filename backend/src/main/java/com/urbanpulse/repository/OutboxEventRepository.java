package com.urbanpulse.repository;

import com.urbanpulse.entity.OutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    /**
     * Locks and returns the oldest events that are due. The events locked by another instance of the
     * monolith are skipped, so two instances never publish the same ones at once.
     *
     * <p>The locks last until the transaction ends. That is why the caller must already have one open:
     * it has to publish the events and mark them before committing.</p>
     */
    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = "SELECT * FROM outbox_events "
            + "WHERE published_at IS NULL AND next_attempt_at <= now() "
            + "ORDER BY created_at "
            + "LIMIT :batchSize "
            + "FOR UPDATE SKIP LOCKED", nativeQuery = true)
    List<OutboxEvent> findPendingForUpdate(@Param("batchSize") int batchSize);

    /** Whether an event that already failed is waiting for its next attempt. */
    @Query(value = "SELECT EXISTS (SELECT 1 FROM outbox_events "
            + "WHERE published_at IS NULL AND attempts > 0 AND next_attempt_at > now())", nativeQuery = true)
    boolean existsWaitingForRetry();

    /** Uses the partial index of the pending events, so the published ones do not slow it down. */
    long countByPublishedAtIsNull();

    /** Never matches a pending event, because its published_at is null. */
    @Modifying
    @Query("DELETE FROM OutboxEvent e WHERE e.publishedAt < :limit")
    int deletePublishedBefore(@Param("limit") Instant limit);
}

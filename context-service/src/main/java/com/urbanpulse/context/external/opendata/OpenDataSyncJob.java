package com.urbanpulse.context.external.opendata;

import com.urbanpulse.context.entity.SourceSyncState;
import com.urbanpulse.context.enums.SyncResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

@Component
@ConditionalOnProperty("context.opendata.enabled")
class OpenDataSyncJob {

    private static final Logger LOGGER = LoggerFactory.getLogger(OpenDataSyncJob.class);

    private final OpenDataSyncService syncService;
    private final OpenDataStore store;
    private final OpenDataProperties properties;
    private final Clock clock;

    OpenDataSyncJob(OpenDataSyncService syncService, OpenDataStore store, OpenDataProperties properties, Clock clock) {
        this.syncService = syncService;
        this.store = store;
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(initialDelayString = "${context.opendata.initial-delay}",
            fixedDelayString = "${context.opendata.poll-delay}")
    void synchronizeDueSources() {
        for (OpenDataSource source : OpenDataSource.values()) {
            try {
                if (isDue(source)) {
                    syncService.synchronize(source);
                }
            } catch (RuntimeException exception) {
                LOGGER.error("{}: the synchronization could not be recorded", source, exception);
            }
        }
    }

    private boolean isDue(OpenDataSource source) {
        Optional<SourceSyncState> state = store.findState(source);
        if (state.isEmpty() || state.get().getLastAttemptAt() == null) {
            return true;
        }
        Duration interval = properties.getInterval(source);
        Duration retryInterval = properties.getRetryInterval();
        Duration wait = state.get().getResult() == SyncResult.FAILURE && retryInterval.compareTo(interval) < 0
                ? retryInterval : interval;
        Instant nextAttempt = state.get().getLastAttemptAt().plus(wait);
        return !clock.instant().isBefore(nextAttempt);
    }
}

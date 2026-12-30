package com.urbanpulse.context.external.opendata;

import com.urbanpulse.context.entity.SourceSyncState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static com.urbanpulse.context.external.opendata.OpenDataSource.MALAGA_BUS_STOPS;
import static com.urbanpulse.context.external.opendata.OpenDataSource.MALAGA_DISTRICTS;
import static com.urbanpulse.context.external.opendata.OpenDataSource.MALAGA_NEIGHBOURHOODS;
import static com.urbanpulse.context.external.opendata.OpenDataSource.MALAGA_TRAFFIC_LIGHTS;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OpenDataSyncJobTest {

    private static final Instant NOW = Instant.parse("2026-12-26T10:00:00Z");

    private final OpenDataSyncService syncService = mock(OpenDataSyncService.class);
    private final OpenDataStore store = mock(OpenDataStore.class);
    private final OpenDataProperties properties = mock(OpenDataProperties.class);
    private final OpenDataSyncJob job = new OpenDataSyncJob(syncService, store, properties,
            Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void configureIntervals() {
        when(properties.getInterval(any())).thenReturn(Duration.ofHours(24));
        when(properties.getRetryInterval()).thenReturn(Duration.ofHours(1));
        when(store.findState(any())).thenReturn(Optional.empty());
    }

    @Test
    void loadsEverySourceWhenThereIsNoData() {
        job.synchronizeDueSources();

        for (OpenDataSource source : OpenDataSource.values()) {
            verify(syncService).synchronize(source);
        }
    }

    @Test
    void waitsForTheIntervalAfterASuccessAndForTheRetryIntervalAfterAFailure() {
        when(store.findState(MALAGA_NEIGHBOURHOODS)).thenReturn(succeeded(Duration.ofHours(23)));
        when(store.findState(MALAGA_DISTRICTS)).thenReturn(succeeded(Duration.ofHours(24)));
        when(store.findState(MALAGA_BUS_STOPS)).thenReturn(failed(Duration.ofMinutes(59)));
        when(store.findState(MALAGA_TRAFFIC_LIGHTS)).thenReturn(failed(Duration.ofHours(1)));

        job.synchronizeDueSources();

        verify(syncService, never()).synchronize(MALAGA_NEIGHBOURHOODS);
        verify(syncService).synchronize(MALAGA_DISTRICTS);
        verify(syncService, never()).synchronize(MALAGA_BUS_STOPS);
        verify(syncService).synchronize(MALAGA_TRAFFIC_LIGHTS);
    }

    @Test
    void anErrorInOneSourceDoesNotStopTheOthers() {
        when(store.findState(MALAGA_NEIGHBOURHOODS)).thenThrow(new DataAccessResourceFailureException("down"));

        job.synchronizeDueSources();

        verify(syncService).synchronize(MALAGA_DISTRICTS);
        verify(syncService).synchronize(MALAGA_TRAFFIC_LIGHTS);
    }

    private static Optional<SourceSyncState> succeeded(Duration ago) {
        SourceSyncState state = new SourceSyncState("TEST");
        state.recordUnchanged(NOW.minus(ago));
        return Optional.of(state);
    }

    private static Optional<SourceSyncState> failed(Duration ago) {
        SourceSyncState state = new SourceSyncState("TEST");
        state.recordFailure(NOW.minus(ago));
        return Optional.of(state);
    }
}

package com.urbanpulse.cache;

import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.persistence.PostPersist;
import javax.persistence.PostRemove;
import javax.persistence.PostUpdate;

/**
 * JPA listener of the entities behind the indicators. It clears the cached summaries once the change is
 * committed, so every present or future operation on them is covered without calling the cache (ADR-38).
 */
@Component
public class DashboardCacheInvalidator {

    private final CacheManager cacheManager;
    private final LoggingCacheErrorHandler errorHandler = new LoggingCacheErrorHandler();

    public DashboardCacheInvalidator(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    @PostPersist
    @PostUpdate
    @PostRemove
    public void onChange(Object entity) {
        // Clearing before the commit would let another request store the old numbers again.
        boolean alreadyRegistered = TransactionSynchronizationManager.getSynchronizations().stream()
                .anyMatch(ClearAfterCommit.class::isInstance);
        if (!alreadyRegistered) {
            TransactionSynchronizationManager.registerSynchronization(new ClearAfterCommit());
        }
    }

    private void clear() {
        // Null when the cache is disabled before anybody asks for it.
        Cache cache = cacheManager.getCache(CacheConfiguration.DASHBOARD_SUMMARY);
        if (cache == null) {
            return;
        }
        try {
            cache.clear();
        } catch (RuntimeException exception) {
            errorHandler.handleCacheClearError(exception, cache);
        }
    }

    private final class ClearAfterCommit implements TransactionSynchronization {

        @Override
        public void afterCommit() {
            clear();
        }
    }
}

package com.urbanpulse.cache;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.interceptor.CacheErrorHandler;

/** A failure of the cache is a warning: the data is read from PostgreSQL (ADR-38). */
class LoggingCacheErrorHandler implements CacheErrorHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(LoggingCacheErrorHandler.class);

    @Override
    public void handleCacheGetError(RuntimeException exception, Cache cache, Object key) {
        warn("read", cache, exception);
    }

    @Override
    public void handleCachePutError(RuntimeException exception, Cache cache, Object key, Object value) {
        warn("write", cache, exception);
    }

    @Override
    public void handleCacheEvictError(RuntimeException exception, Cache cache, Object key) {
        warn("evict", cache, exception);
    }

    @Override
    public void handleCacheClearError(RuntimeException exception, Cache cache) {
        warn("clear", cache, exception);
    }

    // Without the key, which holds what the user typed, and without a stack trace for each request.
    private void warn(String operation, Cache cache, RuntimeException exception) {
        LOGGER.warn("Redis cache unavailable, continuing without it (operation={}, cache={}): {}",
                operation, cache.getName(), exception.toString());
    }
}

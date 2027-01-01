package com.urbanpulse.cache;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanpulse.dto.DashboardSummaryResponse;
import io.lettuce.core.ClientOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.cache.RedisCacheManagerBuilderCustomizer;
import org.springframework.boot.autoconfigure.data.redis.LettuceClientConfigurationBuilderCustomizer;
import org.springframework.cache.annotation.CachingConfigurerSupport;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.BatchStrategies;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheWriter;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;

import java.time.Duration;

/** Cache-aside of the panel indicators in Redis, never essential to answer a request (ADR-38). */
@Configuration
// Outside the transaction (the default order), so an answer from the cache does not use a database connection.
@EnableCaching(order = 0)
public class CacheConfiguration extends CachingConfigurerSupport {

    /** Name of the cache, also the "cache" tag of its metrics. */
    public static final String DASHBOARD_SUMMARY = "dashboard-summary";

    private static final int SCAN_BATCH = 200;

    @Override
    public CacheErrorHandler errorHandler() {
        return new LoggingCacheErrorHandler();
    }

    @Bean
    public RedisCacheManagerBuilderCustomizer dashboardCacheCustomizer(
            RedisConnectionFactory connectionFactory, ObjectMapper objectMapper,
            @Value("${urbanpulse.dashboard.cache-ttl}") Duration timeToLive) {
        // Plain JSON of the response: no Java classes in Redis, and never a JPA entity.
        Jackson2JsonRedisSerializer<DashboardSummaryResponse> json =
                new Jackson2JsonRedisSerializer<>(DashboardSummaryResponse.class);
        json.setObjectMapper(objectMapper);
        RedisCacheConfiguration configuration = RedisCacheConfiguration.defaultCacheConfig()
                .prefixCacheNameWith("urbanpulse:")
                .entryTtl(timeToLive)
                .disableCachingNullValues()
                .serializeValuesWith(SerializationPair.fromSerializer(json));
        // SCAN instead of the default KEYS, which blocks Redis while it goes through all the keys.
        return builder -> builder
                .cacheWriter(RedisCacheWriter.nonLockingRedisCacheWriter(connectionFactory,
                        BatchStrategies.scan(SCAN_BATCH)))
                .withCacheConfiguration(DASHBOARD_SUMMARY, configuration)
                .enableStatistics();
    }

    /** While it reconnects, a command fails at once instead of waiting for the timeout. */
    @Bean
    public LettuceClientConfigurationBuilderCustomizer failFastWhenDisconnected() {
        return builder -> builder.clientOptions(builder.build().getClientOptions()
                .map(ClientOptions::mutate).orElseGet(ClientOptions::builder)
                .disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS)
                .build());
    }
}

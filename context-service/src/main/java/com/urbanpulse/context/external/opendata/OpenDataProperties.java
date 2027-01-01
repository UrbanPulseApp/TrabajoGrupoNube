package com.urbanpulse.context.external.opendata;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.ConstructorBinding;
import org.springframework.util.unit.DataSize;

import java.net.URI;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;

@ConstructorBinding
@ConfigurationProperties("context.opendata")
public class OpenDataProperties {

    private final Duration retryInterval;
    private final Duration connectTimeout;
    private final Duration readTimeout;
    private final int maxAttempts;
    private final Duration retryBackoff;
    private final Duration maxRetryAfter;
    private final DataSize maxSize;
    private final double maxRejectedRatio;
    private final double minSizeRatio;
    private final Map<OpenDataSource, Resource> sources;

    public OpenDataProperties(Duration retryInterval, Duration connectTimeout, Duration readTimeout, int maxAttempts,
                              Duration retryBackoff, Duration maxRetryAfter, DataSize maxSize, double maxRejectedRatio,
                              double minSizeRatio, Map<OpenDataSource, Resource> sources) {
        this.retryInterval = retryInterval;
        this.connectTimeout = connectTimeout;
        this.readTimeout = readTimeout;
        this.maxAttempts = maxAttempts;
        this.retryBackoff = retryBackoff;
        this.maxRetryAfter = maxRetryAfter;
        this.maxSize = maxSize;
        this.maxRejectedRatio = maxRejectedRatio;
        this.minSizeRatio = minSizeRatio;
        this.sources = new EnumMap<>(sources);
        for (OpenDataSource source : OpenDataSource.values()) {
            if (!this.sources.containsKey(source)) {
                throw new IllegalArgumentException("Missing configuration for " + source);
            }
        }
    }

    public Duration getRetryInterval() {
        return retryInterval;
    }

    public Duration getConnectTimeout() {
        return connectTimeout;
    }

    public Duration getReadTimeout() {
        return readTimeout;
    }

    public int getMaxAttempts() {
        return maxAttempts;
    }

    public Duration getRetryBackoff() {
        return retryBackoff;
    }

    public Duration getMaxRetryAfter() {
        return maxRetryAfter;
    }

    public DataSize getMaxSize() {
        return maxSize;
    }

    public double getMaxRejectedRatio() {
        return maxRejectedRatio;
    }

    public double getMinSizeRatio() {
        return minSizeRatio;
    }

    public URI getUrl(OpenDataSource source) {
        return sources.get(source).url;
    }

    public Duration getInterval(OpenDataSource source) {
        return sources.get(source).interval;
    }

    public static class Resource {

        private final URI url;
        private final Duration interval;

        public Resource(URI url, Duration interval) {
            if (url == null || interval == null || interval.isNegative() || interval.isZero()) {
                throw new IllegalArgumentException("Every source needs a URL and a positive interval");
            }
            this.url = url;
            this.interval = interval;
        }
    }
}

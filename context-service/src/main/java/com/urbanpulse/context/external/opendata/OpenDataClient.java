package com.urbanpulse.context.external.opendata;

import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

@Component
class OpenDataClient {

    private static final int MAX_ETAG_LENGTH = 255;

    private final RestTemplate restTemplate;
    private final OpenDataProperties properties;

    OpenDataClient(RestTemplateBuilder builder, OpenDataProperties properties) {
        this.properties = properties;
        this.restTemplate = builder
                .requestFactory(SimpleClientHttpRequestFactory::new)
                .setConnectTimeout(properties.getConnectTimeout())
                .setReadTimeout(properties.getReadTimeout())
                .defaultHeader(HttpHeaders.USER_AGENT, "context-service")
                .build();
    }

    Optional<DownloadedResource> download(URI url, String etag, Instant publishedAt) {
        Duration backoff = properties.getRetryBackoff();
        for (int attempt = 1; ; attempt++) {
            try {
                return request(url, etag, publishedAt);
            } catch (RestClientException exception) {
                if (attempt >= properties.getMaxAttempts() || !isTransient(exception)) {
                    throw new OpenDataException("Download failed after " + attempt + " attempt(s): "
                            + describe(exception), exception);
                }
                pause(retryAfter(exception).orElse(backoff));
                backoff = backoff.multipliedBy(2);
            }
        }
    }

    private Optional<DownloadedResource> request(URI url, String etag, Instant publishedAt) {
        return restTemplate.execute(url, HttpMethod.GET, request -> {
            if (etag != null) {
                request.getHeaders().setIfNoneMatch(etag);
            }
            if (publishedAt != null) {
                request.getHeaders().setIfModifiedSince(publishedAt);
            }
        }, this::read);
    }

    private Optional<DownloadedResource> read(ClientHttpResponse response) throws IOException {
        if (response.getRawStatusCode() == HttpStatus.NOT_MODIFIED.value()) {
            return Optional.empty();
        }
        if (response.getRawStatusCode() != HttpStatus.OK.value()) {
            throw new OpenDataException("Unexpected HTTP status " + response.getRawStatusCode());
        }
        int limit = Math.toIntExact(properties.getMaxSize().toBytes());
        byte[] content = response.getBody().readNBytes(limit + 1);
        if (content.length > limit) {
            throw new OpenDataException("The resource is larger than " + limit + " bytes");
        }
        long expected = response.getHeaders().getContentLength();
        if (expected >= 0 && expected != content.length) {
            throw new IOException("The download was cut off");
        }
        String etag = response.getHeaders().getETag();
        long lastModified = response.getHeaders().getLastModified();
        return Optional.of(new DownloadedResource(content,
                etag == null || etag.length() > MAX_ETAG_LENGTH ? null : etag,
                lastModified < 0 ? null : Instant.ofEpochMilli(lastModified)));
    }

    private boolean isTransient(RestClientException exception) {
        if (exception instanceof ResourceAccessException) {
            return true;
        }
        if (!(exception instanceof RestClientResponseException)) {
            return false;
        }
        int status = ((RestClientResponseException) exception).getRawStatusCode();
        return (status == HttpStatus.TOO_MANY_REQUESTS.value() || status >= 500)
                && retryAfter(exception).orElse(Duration.ZERO).compareTo(properties.getMaxRetryAfter()) <= 0;
    }

    private static Optional<Duration> retryAfter(RestClientException exception) {
        if (!(exception instanceof RestClientResponseException)) {
            return Optional.empty();
        }
        HttpHeaders headers = ((RestClientResponseException) exception).getResponseHeaders();
        String value = headers == null ? null : headers.getFirst(HttpHeaders.RETRY_AFTER);
        if (value == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(Duration.ofSeconds(Math.max(0, Long.parseLong(value.trim()))));
        } catch (NumberFormatException notSeconds) {
            long date = headers.getFirstDate(HttpHeaders.RETRY_AFTER);
            Duration wait = Duration.between(Instant.now(), Instant.ofEpochMilli(date));
            return Optional.of(wait.isNegative() ? Duration.ZERO : wait);
        }
    }

    private static String describe(RestClientException exception) {
        return exception instanceof RestClientResponseException
                ? "HTTP " + ((RestClientResponseException) exception).getRawStatusCode()
                : exception.getMessage();
    }

    private static void pause(Duration duration) {
        try {
            Thread.sleep(duration.toMillis());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new OpenDataException("Interrupted while waiting to retry", exception);
        }
    }
}

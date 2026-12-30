package com.urbanpulse.context.external.opendata;

import java.time.Instant;

final class DownloadedResource {

    private final byte[] content;
    private final String etag;
    private final Instant publishedAt;

    DownloadedResource(byte[] content, String etag, Instant publishedAt) {
        this.content = content;
        this.etag = etag;
        this.publishedAt = publishedAt;
    }

    byte[] getContent() {
        return content;
    }

    String getEtag() {
        return etag;
    }

    Instant getPublishedAt() {
        return publishedAt;
    }
}

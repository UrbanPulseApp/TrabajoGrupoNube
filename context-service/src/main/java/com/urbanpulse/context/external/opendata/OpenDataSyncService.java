package com.urbanpulse.context.external.opendata;

import com.urbanpulse.context.entity.SourceSyncState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class OpenDataSyncService {

    private static final Logger LOGGER = LoggerFactory.getLogger(OpenDataSyncService.class);

    private final Map<OpenDataSource, DatasetAdapter> adapters = new EnumMap<>(OpenDataSource.class);
    private final OpenDataClient client;
    private final OpenDataStore store;
    private final OpenDataProperties properties;
    private final Clock clock;

    OpenDataSyncService(List<DatasetAdapter> adapters, OpenDataClient client, OpenDataStore store,
                        OpenDataProperties properties, Clock clock) {
        adapters.forEach(adapter -> this.adapters.put(adapter.getSource(), adapter));
        this.client = client;
        this.store = store;
        this.properties = properties;
        this.clock = clock;
    }

    public boolean synchronize(OpenDataSource source) {
        try {
            update(source);
            return true;
        } catch (RuntimeException exception) {
            LOGGER.warn("{}: import failed, the last valid data is kept: {}", source, exception.getMessage());
            store.recordFailure(source, clock.instant());
            return false;
        }
    }

    private void update(OpenDataSource source) {
        URI url = properties.getUrl(source);
        Optional<SourceSyncState> previous = store.findState(source)
                .filter(state -> state.getLastSuccessAt() != null && url.toString().equals(state.getResourceUrl()));

        Optional<DownloadedResource> download = client.download(url,
                previous.map(SourceSyncState::getEtag).orElse(null),
                previous.map(SourceSyncState::getPublishedAt).orElse(null));
        if (download.isEmpty()) {
            if (previous.isEmpty()) {
                throw new OpenDataException("HTTP 304 without a previous version");
            }
            store.recordNotModified(source, clock.instant());
            LOGGER.info("{}: not modified", source);
            return;
        }

        DownloadedResource resource = download.get();
        String version = sha256(resource.getContent());
        if (previous.map(SourceSyncState::getResourceVersion).filter(version::equals).isPresent()) {
            store.recordSameContent(source, url, resource, clock.instant());
            LOGGER.info("{}: same content", source);
            return;
        }

        ParsedDataset dataset = adapters.get(source).parse(resource.getContent(), clock.instant());
        validate(dataset, previous.map(SourceSyncState::getValidRecords).orElse(0));
        int changes = store.publish(source, url, resource, version, dataset, clock.instant());
        LOGGER.info("{}: {} valid records, {} rejected, {} changes", source, dataset.getValidRecords(),
                dataset.getRejectedRecords(), changes);
    }

    private void validate(ParsedDataset dataset, int previousRecords) {
        int valid = dataset.getValidRecords();
        int rejected = dataset.getRejectedRecords();
        if (valid == 0) {
            throw new OpenDataException("The resource has no valid records");
        }
        if (rejected > (valid + rejected) * properties.getMaxRejectedRatio()) {
            throw new OpenDataException("Too many invalid records: " + rejected + " of " + (valid + rejected));
        }
        if (valid < previousRecords * properties.getMinSizeRatio()) {
            throw new OpenDataException("Suspicious drop from " + previousRecords + " to " + valid + " records");
        }
    }

    private static String sha256(byte[] content) {
        try {
            StringBuilder hex = new StringBuilder();
            for (byte value : MessageDigest.getInstance("SHA-256").digest(content)) {
                hex.append(String.format("%02x", value));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}

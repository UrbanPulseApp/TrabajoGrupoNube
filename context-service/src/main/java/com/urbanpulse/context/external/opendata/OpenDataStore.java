package com.urbanpulse.context.external.opendata;

import com.urbanpulse.context.entity.SourceSyncState;
import com.urbanpulse.context.entity.UrbanArea;
import com.urbanpulse.context.entity.UrbanAsset;
import com.urbanpulse.context.repository.SourceSyncStateRepository;
import com.urbanpulse.context.repository.UrbanAreaRepository;
import com.urbanpulse.context.repository.UrbanAssetRepository;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
class OpenDataStore {

    private final SourceSyncStateRepository stateRepository;
    private final UrbanAreaRepository areaRepository;
    private final UrbanAssetRepository assetRepository;
    private final JdbcTemplate jdbcTemplate;

    OpenDataStore(SourceSyncStateRepository stateRepository, UrbanAreaRepository areaRepository,
                  UrbanAssetRepository assetRepository, JdbcTemplate jdbcTemplate) {
        this.stateRepository = stateRepository;
        this.areaRepository = areaRepository;
        this.assetRepository = assetRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(readOnly = true)
    public Optional<SourceSyncState> findState(OpenDataSource source) {
        return stateRepository.findBySource(source.name());
    }

    @Transactional
    public int publish(OpenDataSource source, URI url, DownloadedResource resource, String version,
                       ParsedDataset dataset, Instant checkedAt) {
        SourceSyncState state = lockState(source);
        int changes = replace(areaRepository, areaRepository.findBySource(source.name()), dataset.getAreas(),
                UrbanArea::getExternalId, UrbanArea::updateFrom)
                + replace(assetRepository, assetRepository.findBySource(source.name()), dataset.getAssets(),
                UrbanAsset::getExternalId, UrbanAsset::updateFrom);
        state.recordSnapshot(checkedAt, version, dataset.getValidRecords(), dataset.getRejectedRecords());
        updateProvenance(state, url, resource);
        stateRepository.save(state);
        return changes;
    }

    @Transactional
    public void recordSameContent(OpenDataSource source, URI url, DownloadedResource resource, Instant checkedAt) {
        SourceSyncState state = lockState(source);
        state.recordUnchanged(checkedAt);
        updateProvenance(state, url, resource);
        stateRepository.save(state);
    }

    @Transactional
    public void recordNotModified(OpenDataSource source, Instant checkedAt) {
        SourceSyncState state = lockState(source);
        state.recordUnchanged(checkedAt);
        stateRepository.save(state);
    }

    @Transactional
    public void recordFailure(OpenDataSource source, Instant attemptedAt) {
        SourceSyncState state = lockState(source);
        state.recordFailure(attemptedAt);
        stateRepository.save(state);
    }

    private SourceSyncState lockState(OpenDataSource source) {
        jdbcTemplate.query("SELECT pg_advisory_xact_lock(hashtext(?))", resultSet -> { }, source.name());
        return stateRepository.findBySource(source.name()).orElseGet(() -> new SourceSyncState(source.name()));
    }

    private static void updateProvenance(SourceSyncState state, URI url, DownloadedResource resource) {
        state.updateProvenance(url.toString(), OpenDataSource.LICENSE, OpenDataSource.ATTRIBUTION,
                resource.getEtag(), resource.getPublishedAt());
    }

    private static <T> int replace(JpaRepository<T, UUID> repository, List<T> current, List<T> incoming,
                                   Function<T, String> key, BiPredicate<T, T> update) {
        Map<String, T> remaining = current.stream().collect(Collectors.toMap(key, Function.identity()));
        List<T> added = new ArrayList<>();
        int updated = 0;
        for (T record : incoming) {
            T existing = remaining.remove(key.apply(record));
            if (existing == null) {
                added.add(record);
            } else if (update.test(existing, record)) {
                updated++;
            }
        }
        repository.deleteAllInBatch(remaining.values());
        repository.saveAll(added);
        return remaining.size() + added.size() + updated;
    }
}

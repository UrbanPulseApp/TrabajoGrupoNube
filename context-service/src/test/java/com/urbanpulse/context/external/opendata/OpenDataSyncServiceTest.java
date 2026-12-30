package com.urbanpulse.context.external.opendata;

import com.urbanpulse.context.entity.SourceSyncState;
import com.urbanpulse.context.entity.UrbanAsset;
import com.urbanpulse.context.enums.SyncResult;
import com.urbanpulse.context.repository.SourceSyncStateRepository;
import com.urbanpulse.context.repository.UrbanAreaRepository;
import com.urbanpulse.context.repository.UrbanAssetRepository;
import com.urbanpulse.context.support.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.urbanpulse.context.external.opendata.OpenDataSource.MALAGA_BUS_STOPS;
import static com.urbanpulse.context.external.opendata.OpenDataSource.MALAGA_DISTRICTS;
import static com.urbanpulse.context.external.opendata.OpenDataSource.MALAGA_NEIGHBOURHOODS;
import static com.urbanpulse.context.external.opendata.OpenDataSource.MALAGA_TRAFFIC_LIGHTS;
import static org.assertj.core.api.Assertions.assertThat;

class OpenDataSyncServiceTest extends AbstractIntegrationTest {

    private static final StubOpenDataServer SERVER = new StubOpenDataServer();
    private static final String STOPS = Fixtures.read("stops.csv");
    private static final String LIGHTS = Fixtures.read("traffic-lights.geojson");

    @Autowired
    private OpenDataSyncService syncService;
    @Autowired
    private SourceSyncStateRepository stateRepository;
    @Autowired
    private UrbanAreaRepository areaRepository;
    @Autowired
    private UrbanAssetRepository assetRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void registerSources(DynamicPropertyRegistry registry) {
        registry.add("context.opendata.sources.malaga-neighbourhoods.url", () -> SERVER.url("/neighbourhoods"));
        registry.add("context.opendata.sources.malaga-districts.url", () -> SERVER.url("/districts"));
        registry.add("context.opendata.sources.malaga-bus-stops.url", () -> SERVER.url("/stops"));
        registry.add("context.opendata.sources.malaga-traffic-lights.url", () -> SERVER.url("/lights"));
        registry.add("context.opendata.retry-backoff", () -> "PT0.01S");
        registry.add("context.opendata.read-timeout", () -> "PT0.5S");
        registry.add("context.opendata.max-size", () -> "100KB");
    }

    @BeforeEach
    void serveValidResources() {
        SERVER.serve("/neighbourhoods", Fixtures.read("neighbourhoods.geojson"), "\"n1\"");
        SERVER.serve("/districts", Fixtures.read("districts.geojson"), "\"d1\"");
        SERVER.serve("/lights", LIGHTS, "\"l1\"");
        SERVER.serve("/stops", STOPS, "\"s1\"");
    }

    @AfterEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM urban_areas");
        jdbcTemplate.update("DELETE FROM urban_assets");
        jdbcTemplate.update("DELETE FROM source_sync_states");
    }

    @Test
    void importsEverySourceWithItsProvenance() {
        for (OpenDataSource source : OpenDataSource.values()) {
            assertThat(syncService.synchronize(source)).as(source.name()).isTrue();
        }

        assertThat(areaRepository.findBySource(MALAGA_NEIGHBOURHOODS.name())).hasSize(2);
        assertThat(areaRepository.findBySource(MALAGA_DISTRICTS.name())).hasSize(2);
        assertThat(assetRepository.findBySource(MALAGA_BUS_STOPS.name())).hasSize(4);
        assertThat(assetRepository.findBySource(MALAGA_TRAFFIC_LIGHTS.name())).hasSize(2);
        SourceSyncState state = state(MALAGA_BUS_STOPS);
        assertThat(state.getResult()).isEqualTo(SyncResult.SUCCESS);
        assertThat(state.getValidRecords()).isEqualTo(4);
        assertThat(state.getResourceUrl()).isEqualTo(SERVER.url("/stops"));
        assertThat(state.getLicense()).isEqualTo("CC BY 4.0");
        assertThat(state.getAttribution()).contains("Ayuntamiento de Málaga");
        assertThat(state.getEtag()).isEqualTo("\"s1\"");
        assertThat(state.getPublishedAt()).isEqualTo(Instant.parse("2026-12-26T04:10:07Z"));
        assertThat(state.getResourceVersion()).hasSize(64);
    }

    @Test
    void anUnmodifiedResourceOnlyUpdatesTheCheckDate() {
        syncService.synchronize(MALAGA_BUS_STOPS);
        SourceSyncState first = state(MALAGA_BUS_STOPS);
        Map<String, UUID> before = assetIds(MALAGA_BUS_STOPS);

        assertThat(syncService.synchronize(MALAGA_BUS_STOPS)).isTrue();

        SourceSyncState second = state(MALAGA_BUS_STOPS);
        assertThat(second.getLastSuccessAt()).isAfter(first.getLastSuccessAt());
        assertThat(second.getPublishedAt()).isEqualTo(first.getPublishedAt());
        assertThat(second.getResourceVersion()).isEqualTo(first.getResourceVersion());
        assertThat(assetIds(MALAGA_BUS_STOPS)).isEqualTo(before);
    }

    @Test
    void theFingerprintDetectsTheSameContentWithoutAnEtag() {
        SERVER.serve("/stops", STOPS, null);
        syncService.synchronize(MALAGA_BUS_STOPS);
        SourceSyncState first = state(MALAGA_BUS_STOPS);

        assertThat(syncService.synchronize(MALAGA_BUS_STOPS)).isTrue();

        assertThat(state(MALAGA_BUS_STOPS).getResourceVersion()).isEqualTo(first.getResourceVersion());
        assertThat(state(MALAGA_BUS_STOPS).getLastSuccessAt()).isAfter(first.getLastSuccessAt());
        assertThat(assetRepository.findBySource(MALAGA_BUS_STOPS.name())).hasSize(4);
    }

    @Test
    void aRegeneratedFileWithTheSameRecordsDoesNotCreateDuplicatesNorTouchThem() {
        syncService.synchronize(MALAGA_TRAFFIC_LIGHTS);
        Map<String, UUID> ids = assetIds(MALAGA_TRAFFIC_LIGHTS);
        Instant ingestedAt = asset(MALAGA_TRAFFIC_LIGHTS, "19120").getIngestedAt();

        SERVER.serve("/lights", LIGHTS.replace("1a2b07676ff", "ffffffffff")
                .replace("2026-12-26T03:55:50.630Z", "2026-12-27T03:55:50.630Z"), "\"l2\"");
        assertThat(syncService.synchronize(MALAGA_TRAFFIC_LIGHTS)).isTrue();

        assertThat(state(MALAGA_TRAFFIC_LIGHTS).getEtag()).isEqualTo("\"l2\"");
        assertThat(assetIds(MALAGA_TRAFFIC_LIGHTS)).isEqualTo(ids);
        assertThat(asset(MALAGA_TRAFFIC_LIGHTS, "19120").getIngestedAt()).isEqualTo(ingestedAt);
    }

    @Test
    void aNewVersionUpdatesAddsAndRemovesRecords() {
        syncService.synchronize(MALAGA_BUS_STOPS);
        syncService.synchronize(MALAGA_TRAFFIC_LIGHTS);
        Map<String, UUID> before = assetIds(MALAGA_BUS_STOPS);

        SERVER.serve("/stops", STOPS.replace("Plaza de la Merced", "Merced")
                .replace(",9905,", ",9906,"), "\"s2\"");
        assertThat(syncService.synchronize(MALAGA_BUS_STOPS)).isTrue();

        assertThat(assetIds(MALAGA_BUS_STOPS)).containsOnlyKeys("103", "104", "105", "9906")
                .containsEntry("103", before.get("103"));
        assertThat(asset(MALAGA_BUS_STOPS, "103").getName()).isEqualTo("Merced");
        assertThat(assetRepository.findBySource(MALAGA_TRAFFIC_LIGHTS.name())).hasSize(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "<html>Maintenance</html>",
            "stop_code,stop_name,stop_lat,stop_lon\n",
            "stop_code,stop_name,stop_lat,stop_lon\n103,Merced,36.72,-4.41\n",
            "stop_code,stop_name,stop_lat,stop_lon\n1,A,36.7,-4.4\n2,B,36.7,-4.4\n3,C,36.7,-4.4\n4,D,0,0\n"
    })
    void aSuspiciousFileKeepsTheLastValidVersion(String content) {
        syncService.synchronize(MALAGA_BUS_STOPS);
        SourceSyncState valid = state(MALAGA_BUS_STOPS);
        Map<String, UUID> before = assetIds(MALAGA_BUS_STOPS);

        SERVER.serve("/stops", content, "\"broken\"");

        assertThat(syncService.synchronize(MALAGA_BUS_STOPS)).isFalse();
        assertLastValidVersionIsKept(valid, before);
    }

    @Test
    void aServerErrorIsRetriedAndKeepsTheLastValidVersion() {
        syncService.synchronize(MALAGA_BUS_STOPS);
        SourceSyncState valid = state(MALAGA_BUS_STOPS);
        Map<String, UUID> before = assetIds(MALAGA_BUS_STOPS);

        SERVER.fail("/stops", 503, null);

        assertThat(syncService.synchronize(MALAGA_BUS_STOPS)).isFalse();
        assertThat(SERVER.getRequests()).isEqualTo(3);
        assertLastValidVersionIsKept(valid, before);

        SERVER.serve("/stops", STOPS, "\"s1\"");
        assertThat(syncService.synchronize(MALAGA_BUS_STOPS)).isTrue();
        assertThat(state(MALAGA_BUS_STOPS).getResult()).isEqualTo(SyncResult.SUCCESS);
    }

    @Test
    void permanentErrorsAndLongWaitsAreNotRetried() {
        SERVER.fail("/stops", 404, null);
        assertThat(syncService.synchronize(MALAGA_BUS_STOPS)).isFalse();
        assertThat(SERVER.getRequests()).isEqualTo(1);

        SERVER.fail("/stops", 429, "3600");
        assertThat(syncService.synchronize(MALAGA_BUS_STOPS)).isFalse();
        assertThat(SERVER.getRequests()).isEqualTo(1);
        assertThat(state(MALAGA_BUS_STOPS).getLastSuccessAt()).isNull();
    }

    @Test
    void aSlowServerTimesOut() {
        SERVER.delay("/stops", 1500);

        assertThat(syncService.synchronize(MALAGA_BUS_STOPS)).isFalse();
        assertThat(state(MALAGA_BUS_STOPS).getResult()).isEqualTo(SyncResult.FAILURE);
    }

    @Test
    void aFileThatIsTooLargeIsRefused() {
        SERVER.serve("/stops", STOPS + " ".repeat(110 * 1024), null);

        assertThat(syncService.synchronize(MALAGA_BUS_STOPS)).isFalse();
        assertThat(assetRepository.findBySource(MALAGA_BUS_STOPS.name())).isEmpty();
    }

    @Test
    void aDatabaseErrorWhilePublishingRollsBackTheWholeSnapshot() {
        syncService.synchronize(MALAGA_BUS_STOPS);
        SourceSyncState valid = state(MALAGA_BUS_STOPS);
        Map<String, UUID> before = assetIds(MALAGA_BUS_STOPS);

        SERVER.serve("/stops", STOPS.replace(",9905,", ",9906,").replace("Fernando", "Fer\u0000nando"), "\"s2\"");

        assertThat(syncService.synchronize(MALAGA_BUS_STOPS)).isFalse();
        assertLastValidVersionIsKept(valid, before);
    }

    private void assertLastValidVersionIsKept(SourceSyncState valid, Map<String, UUID> assets) {
        SourceSyncState state = state(MALAGA_BUS_STOPS);
        assertThat(state.getResult()).isEqualTo(SyncResult.FAILURE);
        assertThat(state.getLastAttemptAt()).isAfter(valid.getLastAttemptAt());
        assertThat(state.getLastSuccessAt()).isEqualTo(valid.getLastSuccessAt());
        assertThat(state.getResourceVersion()).isEqualTo(valid.getResourceVersion());
        assertThat(state.getEtag()).isEqualTo(valid.getEtag());
        assertThat(state.getValidRecords()).isEqualTo(valid.getValidRecords());
        assertThat(assetIds(MALAGA_BUS_STOPS)).isEqualTo(assets);
    }

    private SourceSyncState state(OpenDataSource source) {
        return stateRepository.findBySource(source.name()).orElseThrow();
    }

    private Map<String, UUID> assetIds(OpenDataSource source) {
        return assetRepository.findBySource(source.name()).stream()
                .collect(Collectors.toMap(UrbanAsset::getExternalId, UrbanAsset::getId));
    }

    private UrbanAsset asset(OpenDataSource source, String externalId) {
        return assetRepository.findBySource(source.name()).stream()
                .collect(Collectors.toMap(UrbanAsset::getExternalId, Function.identity())).get(externalId);
    }
}

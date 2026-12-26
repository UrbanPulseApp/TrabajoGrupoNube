package com.urbanpulse.context.repository;

import com.urbanpulse.context.entity.ExternalObservation;
import com.urbanpulse.context.entity.SourceSyncState;
import com.urbanpulse.context.entity.UrbanArea;
import com.urbanpulse.context.entity.UrbanAsset;
import com.urbanpulse.context.entity.WeatherStation;
import com.urbanpulse.context.enums.ObservationMetric;
import com.urbanpulse.context.enums.SyncResult;
import com.urbanpulse.context.enums.UrbanAreaType;
import com.urbanpulse.context.enums.UrbanAssetType;
import com.urbanpulse.context.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import javax.persistence.EntityManager;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Transactional
class ContextSchemaTest extends AbstractIntegrationTest {

    private static final String CITY_CENTRE_BOUNDARY = "{\"type\":\"MultiPolygon\",\"coordinates\":"
            + "[[[[-4.43,36.71],[-4.41,36.71],[-4.41,36.73],[-4.43,36.73],[-4.43,36.71]]]]}";

    @Autowired
    private UrbanAreaRepository urbanAreaRepository;
    @Autowired
    private UrbanAssetRepository urbanAssetRepository;
    @Autowired
    private SourceSyncStateRepository sourceSyncStateRepository;
    @Autowired
    private WeatherStationRepository weatherStationRepository;
    @Autowired
    private ExternalObservationRepository externalObservationRepository;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void applicationRoleCannotChangeTheSchema() {
        assertThat(jdbcTemplate.queryForObject("SELECT current_user", String.class)).isEqualTo("context_app");
        assertThatThrownBy(() -> jdbcTemplate.execute("CREATE TABLE forbidden (id integer)"))
                .hasMessageContaining("permission denied");
    }

    @Test
    void keepsTheBoundaryOfAnArea() {
        UrbanArea saved = urbanAreaRepository.saveAndFlush(area("centro", CITY_CENTRE_BOUNDARY));
        entityManager.clear();

        UrbanArea found = urbanAreaRepository.findById(saved.getId()).orElseThrow();

        assertThat(found.getType()).isEqualTo(UrbanAreaType.DISTRITO);
        assertThat(found.getBoundary()).isEqualTo(CITY_CENTRE_BOUNDARY);
    }

    @ParameterizedTest
    @ValueSource(strings = {"not json", "{}", "{\"type\":\"Point\",\"coordinates\":[-4.42,36.72]}"})
    void rejectsABoundaryThatIsNotAGeoJsonPolygon(String boundary) {
        assertThatThrownBy(() -> urbanAreaRepository.saveAndFlush(area("centro", boundary)))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void rejectsCoordinatesOutOfRange() {
        assertThatThrownBy(() -> urbanAssetRepository.saveAndFlush(busStop("stop-1", -200)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsTheSameAssetTwice() {
        urbanAssetRepository.saveAndFlush(busStop("stop-1", -4.42));

        assertThatThrownBy(() -> urbanAssetRepository.saveAndFlush(busStop("stop-1", -4.42)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void keepsOneSyncStatePerSource() {
        sourceSyncStateRepository.saveAndFlush(pendingSync());

        assertThatThrownBy(() -> sourceSyncStateRepository.saveAndFlush(pendingSync()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsTheSameAreaTwice() {
        urbanAreaRepository.saveAndFlush(area("centro", CITY_CENTRE_BOUNDARY));

        assertThatThrownBy(() -> urbanAreaRepository.saveAndFlush(area("centro", CITY_CENTRE_BOUNDARY)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsTheSameObservationTwice() {
        Instant observedAt = Instant.parse("2026-12-26T10:00:00Z");
        WeatherStation station = weatherStationRepository.saveAndFlush(new WeatherStation("TEST1", "Test station",
                36.67, -4.48, observedAt));
        externalObservationRepository.saveAndFlush(temperature(station, observedAt));

        assertThatThrownBy(() -> externalObservationRepository.saveAndFlush(temperature(station, observedAt)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private static ExternalObservation temperature(WeatherStation station, Instant observedAt) {
        return new ExternalObservation(station, ObservationMetric.TEMPERATURE, 17.5, "°C",
                observedAt, Instant.now(), null);
    }

    private static SourceSyncState pendingSync() {
        return new SourceSyncState("TEST", null, null, null, SyncResult.PENDING, 0, 0);
    }

    private static UrbanAsset busStop(String externalId, double longitude) {
        return new UrbanAsset("TEST", externalId, UrbanAssetType.BUS_STOP, "Test stop",
                36.72, longitude, Instant.now());
    }

    private static UrbanArea area(String externalId, String boundary) {
        return new UrbanArea("TEST", externalId, UrbanAreaType.DISTRITO, "Centro", boundary, Instant.now());
    }
}

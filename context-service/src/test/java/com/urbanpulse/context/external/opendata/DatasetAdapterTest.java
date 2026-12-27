package com.urbanpulse.context.external.opendata;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanpulse.context.entity.UrbanArea;
import com.urbanpulse.context.entity.UrbanAsset;
import com.urbanpulse.context.enums.UrbanAreaType;
import com.urbanpulse.context.enums.UrbanAssetType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DatasetAdapterTest {

    private static final Instant NOW = Instant.parse("2026-12-26T10:00:00Z");

    private final GeoJsonReader reader = new GeoJsonReader(new ObjectMapper());
    private final OpenDataConfiguration configuration = new OpenDataConfiguration();
    private final DatasetAdapter neighbourhoods = configuration.neighbourhoodAdapter(reader);
    private final DatasetAdapter districts = configuration.districtAdapter(reader);
    private final DatasetAdapter trafficLights = new TrafficLightAdapter(reader);
    private final DatasetAdapter busStops = new BusStopAdapter();

    @Test
    void readsNeighbourhoods() {
        ParsedDataset dataset = parse(neighbourhoods, Fixtures.read("neighbourhoods.geojson"));

        assertThat(dataset.getRejectedRecords()).isZero();
        assertThat(dataset.getAreas()).extracting(UrbanArea::getExternalId).containsExactly("1591", "1877");
        UrbanArea area = dataset.getAreas().get(0);
        assertThat(area.getSource()).isEqualTo("MALAGA_NEIGHBOURHOODS");
        assertThat(area.getType()).isEqualTo(UrbanAreaType.BARRIO);
        assertThat(area.getName()).isEqualTo("SANTA ISABEL");
        assertThat(area.getBoundary())
                .startsWith("{\"type\":\"Polygon\",\"coordinates\":[[[-4.44372132,36.69348864],[-4.44406331,");
    }

    @Test
    void readsDistrictsWithSeveralPolygons() {
        ParsedDataset dataset = parse(districts, Fixtures.read("districts.geojson"));

        assertThat(dataset.getAreas()).extracting(UrbanArea::getName)
                .containsExactly("CHURRIANA", "CARRETERA DE CADIZ");
        assertThat(dataset.getAreas()).extracting(UrbanArea::getType).containsOnly(UrbanAreaType.DISTRITO);
        assertThat(dataset.getAreas().get(1).getBoundary()).startsWith("{\"type\":\"MultiPolygon\"");
    }

    @Test
    void readsTrafficLightsByTheirMunicipalIdentifier() {
        ParsedDataset dataset = parse(trafficLights, Fixtures.read("traffic-lights.geojson"));

        UrbanAsset light = dataset.getAssets().get(0);
        assertThat(light.getExternalId()).isEqualTo("19120");
        assertThat(light.getType()).isEqualTo(UrbanAssetType.TRAFFIC_LIGHT);
        assertThat(light.getLatitude()).isEqualTo(36.71333595);
        assertThat(light.getLongitude()).isEqualTo(-4.42858458);
        assertThat(light.getMetadata()).containsEntry("address", "CALLE CUARTELES, 42")
                .containsEntry("description", "Intersección con Plaza de Toros Vieja");
    }

    @Test
    void readsBusStopsByTheirPublicCode() {
        ParsedDataset dataset = parse(busStops, "\uFEFF" + Fixtures.read("stops.csv"));

        assertThat(dataset.getRejectedRecords()).isZero();
        assertThat(dataset.getAssets()).extracting(UrbanAsset::getExternalId)
                .containsExactly("103", "104", "105", "9905");
        UrbanAsset stop = dataset.getAssets().get(1);
        assertThat(stop.getName()).isEqualTo("Compás de la Victoria");
        assertThat(stop.getLatitude()).isEqualTo(36.727403106797);
        assertThat(stop.getLongitude()).isEqualTo(-4.41353701277242);
    }

    @Test
    void rejectsOnlyTheInvalidBusStops() {
        ParsedDataset dataset = parse(busStops, "stop_code,stop_name,stop_lat,stop_lon\n"
                + "1,\"Stop, with comma\",36.72,-4.42\n"
                + "1,Repeated,36.72,-4.42\n"
                + "2,Swapped,-4.42,36.72\n"
                + "3,No coordinates,,\n"
                + ",No code,36.72,-4.42\n"
                + "4,Cut off,36.7\n");

        assertThat(dataset.getAssets()).extracting(UrbanAsset::getName).containsExactly("Stop, with comma");
        assertThat(dataset.getRejectedRecords()).isEqualTo(5);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "null",
            "{\"type\":\"Point\",\"coordinates\":[-4.42,36.72]}",
            "{\"type\":\"Polygon\",\"coordinates\":[]}",
            "{\"type\":\"Polygon\",\"coordinates\":[[[-4.42,36.72],[-4.41,36.72],[-4.42,36.72]]]}",
            "{\"type\":\"Polygon\",\"coordinates\":[[[-4.42,36.72],[-4.41,36.72],[-4.41,36.73],[-4.42,36.73]]]}",
            "{\"type\":\"Polygon\",\"coordinates\":[[[36.72,-4.42],[36.72,-4.41],[36.73,-4.41],[36.72,-4.42]]]}",
            "{\"type\":\"Polygon\",\"coordinates\":[[[\"a\",36.72],[-4.41,36.72],[-4.41,36.73],[\"a\",36.72]]]}"
    })
    void rejectsInvalidBoundaries(String geometry) {
        ParsedDataset dataset = parse(neighbourhoods, "{\"type\":\"FeatureCollection\",\"features\":[{\"geometry\":"
                + geometry + ",\"properties\":{\"ID_BARRIO\":1,\"NOMBARRIO\":\"X\"}}]}");

        assertThat(dataset.getAreas()).isEmpty();
        assertThat(dataset.getRejectedRecords()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "<html>Error</html>", "[]", "{\"type\":\"FeatureCollection\"}",
            "{\"type\":\"FeatureCollection\",\"features\":[],"
                    + "\"crs\":{\"properties\":{\"name\":\"urn:ogc:def:crs:EPSG::25830\"}}}"})
    void refusesAResourceThatIsNotTheExpectedGeoJson(String content) {
        assertThatThrownBy(() -> parse(neighbourhoods, content)).isInstanceOf(OpenDataException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "<html>Error</html>", "stop_id,stop_name\n1,Test\n"})
    void refusesACsvWithoutTheExpectedColumns(String content) {
        assertThatThrownBy(() -> parse(busStops, content)).isInstanceOf(OpenDataException.class);
    }

    private static ParsedDataset parse(DatasetAdapter adapter, String content) {
        return adapter.parse(content.getBytes(StandardCharsets.UTF_8), NOW);
    }
}

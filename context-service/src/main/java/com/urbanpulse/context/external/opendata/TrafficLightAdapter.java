package com.urbanpulse.context.external.opendata;

import com.fasterxml.jackson.databind.JsonNode;
import com.urbanpulse.context.entity.UrbanAsset;
import com.urbanpulse.context.enums.UrbanAssetType;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

@Component
class TrafficLightAdapter implements DatasetAdapter {

    private static final int MAX_METADATA_LENGTH = 500;

    private final GeoJsonReader reader;

    TrafficLightAdapter(GeoJsonReader reader) {
        this.reader = reader;
    }

    @Override
    public OpenDataSource getSource() {
        return OpenDataSource.MALAGA_TRAFFIC_LIGHTS;
    }

    @Override
    public ParsedDataset parse(byte[] content, Instant ingestedAt) {
        Map<String, UrbanAsset> assets = new LinkedHashMap<>();
        int rejected = 0;
        for (JsonNode feature : reader.readFeatures(content)) {
            Optional<String> id = reader.text(feature, "ID", 100);
            Optional<double[]> point = reader.point(feature.path("geometry"));
            if (id.isEmpty() || point.isEmpty() || assets.containsKey(id.get())) {
                rejected++;
                continue;
            }
            assets.put(id.get(), new UrbanAsset(getSource().name(), id.get(), UrbanAssetType.TRAFFIC_LIGHT,
                    reader.text(feature, "NOMBRE", 200).orElse(null), point.get()[1], point.get()[0],
                    metadata(feature), ingestedAt));
        }
        return ParsedDataset.ofAssets(assets.values(), rejected);
    }

    private Map<String, String> metadata(JsonNode feature) {
        Map<String, String> metadata = new HashMap<>();
        reader.text(feature, "DIRECCION", MAX_METADATA_LENGTH).ifPresent(value -> metadata.put("address", value));
        reader.text(feature, "DESCRIPCION", MAX_METADATA_LENGTH).ifPresent(value -> metadata.put("description", value));
        return metadata;
    }
}

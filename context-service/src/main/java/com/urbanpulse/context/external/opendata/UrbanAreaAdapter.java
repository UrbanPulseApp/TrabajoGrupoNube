package com.urbanpulse.context.external.opendata;

import com.fasterxml.jackson.databind.JsonNode;
import com.urbanpulse.context.entity.UrbanArea;
import com.urbanpulse.context.enums.UrbanAreaType;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

class UrbanAreaAdapter implements DatasetAdapter {

    private final GeoJsonReader reader;
    private final OpenDataSource source;
    private final UrbanAreaType type;
    private final String idProperty;
    private final String nameProperty;

    UrbanAreaAdapter(GeoJsonReader reader, OpenDataSource source, UrbanAreaType type,
                     String idProperty, String nameProperty) {
        this.reader = reader;
        this.source = source;
        this.type = type;
        this.idProperty = idProperty;
        this.nameProperty = nameProperty;
    }

    @Override
    public OpenDataSource getSource() {
        return source;
    }

    @Override
    public ParsedDataset parse(byte[] content, Instant ingestedAt) {
        Map<String, UrbanArea> areas = new LinkedHashMap<>();
        int rejected = 0;
        for (JsonNode feature : reader.readFeatures(content)) {
            Optional<String> id = reader.text(feature, idProperty, 100);
            Optional<String> name = reader.text(feature, nameProperty, 200);
            Optional<String> boundary = reader.boundary(feature.path("geometry"));
            if (id.isEmpty() || name.isEmpty() || boundary.isEmpty() || areas.containsKey(id.get())) {
                rejected++;
                continue;
            }
            areas.put(id.get(), new UrbanArea(source.name(), id.get(), type, name.get(), boundary.get(), ingestedAt));
        }
        return ParsedDataset.ofAreas(areas.values(), rejected);
    }
}

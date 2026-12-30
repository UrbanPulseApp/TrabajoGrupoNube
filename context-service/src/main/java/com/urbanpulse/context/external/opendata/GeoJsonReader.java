package com.urbanpulse.context.external.opendata;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Optional;

@Component
class GeoJsonReader {

    private static final int MIN_RING_POSITIONS = 4;

    private final ObjectMapper objectMapper;

    GeoJsonReader(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    JsonNode readFeatures(byte[] content) {
        JsonNode root;
        try {
            root = objectMapper.readTree(content);
        } catch (IOException exception) {
            throw new OpenDataException("The resource is not valid JSON", exception);
        }
        if (root == null || !"FeatureCollection".equals(root.path("type").asText())
                || !root.path("features").isArray()) {
            throw new OpenDataException("The resource is not a GeoJSON FeatureCollection");
        }
        JsonNode crs = root.path("crs").path("properties").path("name");
        if (crs.isTextual() && !crs.asText().endsWith(":4326") && !crs.asText().endsWith(":CRS84")) {
            throw new OpenDataException("Unsupported coordinate reference system: " + crs.asText());
        }
        return root.path("features");
    }

    Optional<String> text(JsonNode feature, String property, int maxLength) {
        JsonNode value = feature.path("properties").path(property);
        if (!value.isTextual() && !value.isIntegralNumber()) {
            return Optional.empty();
        }
        String text = value.asText().trim();
        return text.isEmpty() || text.length() > maxLength ? Optional.empty() : Optional.of(text);
    }

    Optional<double[]> point(JsonNode geometry) {
        if (!"Point".equals(geometry.path("type").asText()) || !isValidPosition(geometry.path("coordinates"))) {
            return Optional.empty();
        }
        JsonNode position = geometry.path("coordinates");
        return Optional.of(new double[]{position.get(0).asDouble(), position.get(1).asDouble()});
    }

    Optional<String> boundary(JsonNode geometry) {
        String type = geometry.path("type").asText();
        JsonNode coordinates = geometry.path("coordinates");
        ArrayNode normalized;
        if ("Polygon".equals(type)) {
            normalized = polygon(coordinates);
        } else if ("MultiPolygon".equals(type)) {
            normalized = multiPolygon(coordinates);
        } else {
            return Optional.empty();
        }
        if (normalized == null) {
            return Optional.empty();
        }
        ObjectNode boundary = objectMapper.createObjectNode();
        boundary.put("type", type);
        boundary.set("coordinates", normalized);
        return Optional.of(boundary.toString());
    }

    private ArrayNode multiPolygon(JsonNode polygons) {
        if (!polygons.isArray() || polygons.isEmpty()) {
            return null;
        }
        ArrayNode normalized = objectMapper.createArrayNode();
        for (JsonNode polygon : polygons) {
            ArrayNode rings = polygon(polygon);
            if (rings == null) {
                return null;
            }
            normalized.add(rings);
        }
        return normalized;
    }

    private ArrayNode polygon(JsonNode rings) {
        if (!rings.isArray() || rings.isEmpty()) {
            return null;
        }
        ArrayNode normalized = objectMapper.createArrayNode();
        for (JsonNode ring : rings) {
            ArrayNode positions = ring(ring);
            if (positions == null) {
                return null;
            }
            normalized.add(positions);
        }
        return normalized;
    }

    private ArrayNode ring(JsonNode ring) {
        if (!ring.isArray() || ring.size() < MIN_RING_POSITIONS) {
            return null;
        }
        ArrayNode normalized = objectMapper.createArrayNode();
        for (JsonNode position : ring) {
            if (!isValidPosition(position)) {
                return null;
            }
            normalized.addArray().add(position.get(0).asDouble()).add(position.get(1).asDouble());
        }
        return normalized.get(0).equals(normalized.get(normalized.size() - 1)) ? normalized : null;
    }

    private boolean isValidPosition(JsonNode position) {
        return position.isArray() && position.size() >= 2
                && position.get(0).isNumber() && position.get(1).isNumber()
                && MalagaBounds.contains(position.get(1).asDouble(), position.get(0).asDouble());
    }
}

package com.urbanpulse.service;

import com.urbanpulse.dto.OpenDataIncidentResponse;
import com.urbanpulse.dto.OpenDataIncidentsResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class OpenDataIncidentService {

    private static final Logger log = LoggerFactory.getLogger(OpenDataIncidentService.class);
    private static final int[] SUPPORTED_YEARS = {2026};
    private static final double GECOR_MALAGA_LATITUDE_OFFSET = 0.4;

    /**
     * Upper bound of points per response (ADR-20). The historic map is a spatial query, like
     * GET /api/incidents/map (ADR-24): it is not paginated, it is capped and reports truncation.
     */
    public static final int MAX_LIMIT = 5000;

    // The CSV ships inside the application and never changes while it runs: parse it once.
    private volatile Dataset dataset;

    /**
     * Devuelve como mucho {@code limit} expedientes, en el orden del fichero (identificador
     * GECOR-año-fila), con el total disponible y si la respuesta se ha recortado.
     */
    public OpenDataIncidentsResponse getIncidents(int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new IllegalArgumentException("limit debe estar entre 1 y " + MAX_LIMIT);
        }
        Dataset current = dataset();
        List<OpenDataIncidentResponse> all = current.incidents;
        boolean truncated = all.size() > limit;
        List<OpenDataIncidentResponse> items = truncated ? all.subList(0, limit) : all;

        return new OpenDataIncidentsResponse(
                new ArrayList<>(items),
                new ArrayList<>(current.yearsIncluded),
                new ArrayList<>(current.unavailableYears),
                current.loadedAt,
                all.size(),
                truncated
        );
    }

    private Dataset dataset() {
        Dataset current = dataset;
        if (current != null) return current;
        synchronized (this) {
            if (dataset == null) {
                Dataset loaded = loadDataset();
                // Keep retrying on the next request if nothing could be read.
                if (loaded.yearsIncluded.isEmpty()) return loaded;
                dataset = loaded;
            }
            return dataset;
        }
    }

    private Dataset loadDataset() {
        List<OpenDataIncidentResponse> allIncidents = new ArrayList<>();
        List<Integer> yearsIncluded = new ArrayList<>();
        List<Integer> unavailableYears = new ArrayList<>();

        for (int year : SUPPORTED_YEARS) {
            List<OpenDataIncidentResponse> yearIncidents = loadGecorCsvDataset(year);
            if (!yearIncidents.isEmpty()) {
                allIncidents.addAll(yearIncidents);
                yearsIncluded.add(year);
            } else {
                unavailableYears.add(year);
            }
        }
        return new Dataset(allIncidents, yearsIncluded, unavailableYears, Instant.now());
    }

    private static final class Dataset {
        private final List<OpenDataIncidentResponse> incidents;
        private final List<Integer> yearsIncluded;
        private final List<Integer> unavailableYears;
        private final Instant loadedAt;

        private Dataset(List<OpenDataIncidentResponse> incidents, List<Integer> yearsIncluded,
                        List<Integer> unavailableYears, Instant loadedAt) {
            this.incidents = Collections.unmodifiableList(incidents);
            this.yearsIncluded = Collections.unmodifiableList(yearsIncluded);
            this.unavailableYears = Collections.unmodifiableList(unavailableYears);
            this.loadedAt = loadedAt;
        }
    }

    /**
     * Lee un fichero CSV estático de recursos para un año determinado.
     */
    public List<OpenDataIncidentResponse> loadGecorCsvDataset(int year) {
        String path = String.format("data/gecor/gecor-%d.csv", year);
        ClassPathResource resource = new ClassPathResource(path);

        if (!resource.exists()) {
            log.warn("No se encontró el archivo CSV local para GECOR {}: {}", year, path);
            return List.of();
        }

        List<OpenDataIncidentResponse> incidents = new ArrayList<>();

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8))) {

            String line = reader.readLine();
            if (line == null) return List.of();

            String delimiter = detectDelimiter(line);
            Map<String, Integer> columnsByName = indexHeader(splitCsvLine(line, delimiter));
            int rowCount = 0;
            int invalidRows = 0;

            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) continue;

                OpenDataIncidentResponse dto = mapCsvLineToDTO(
                        splitCsvLine(line, delimiter), columnsByName, year, ++rowCount);
                if (dto != null) {
                    incidents.add(dto);
                } else {
                    invalidRows++;
                }
            }

            log.info("Cargadas {} incidencias GECOR para el año {} desde el archivo CSV local. Filas inválidas: {}.",
                    incidents.size(), year, invalidRows);
        } catch (Exception e) {
            log.error("Error al procesar el dataset CSV local GECOR {}: {}", year, e.getMessage());
        }

        return incidents;
    }

    private OpenDataIncidentResponse mapCsvLineToDTO(String[] columns, Map<String, Integer> columnsByName,
                                                     int year, int rowCount) {
        try {
            String code = valueAt(columns, columnsByName, "CODIGO");
            String registeredAt = valueAt(columns, columnsByName, "FECHA_REGISTRO");
            String resolvedAt = valueAt(columns, columnsByName, "FECHA_RESOLUCION");
            String priority = valueAt(columns, columnsByName, "PRIORIDAD");
            String address = valueAt(columns, columnsByName, "DIRECCION");
            String longitudeText = valueAt(columns, columnsByName, "LONGITUD");
            String latitudeText = valueAt(columns, columnsByName, "LATITUD");
            String type = valueAt(columns, columnsByName, "TIPO");
            String department = valueAt(columns, columnsByName, "RESPONSABLE");

            if (code.isBlank() && address.isBlank() && type.isBlank()) return null;

            Double latitude = parseCoordinate(latitudeText, -90, 90);
            Double longitude = parseCoordinate(longitudeText, -180, 180);
            if (looksLikeSwappedMalagaCoordinates(latitude, longitude)) {
                Double correctedLatitude = longitude;
                longitude = latitude;
                latitude = correctedLatitude;
            }
            latitude = normalizeGecorLatitude(latitude, longitude);
            if (latitude == null || longitude == null) {
                log.warn("Se omite la fila GECOR {} por coordenadas inválidas: lat={}, lon={}",
                        rowCount, latitudeText, longitudeText);
                return null;
            }

            OpenDataIncidentResponse dto = new OpenDataIncidentResponse();
            dto.setId(String.format("GECOR-%d-%04d", year, rowCount));
            dto.setTitle(code.isEmpty() ? "Incidencia GECOR " + year : code);
            dto.setDescription(buildDescription(address, type, priority, registeredAt));
            dto.setCategory(type.isEmpty() ? "GENERAL" : type);
            dto.setDepartment(department.isEmpty() ? "AYTO_MALAGA" : department);
            dto.setResolvedDate(parseDate(resolvedAt, year));
            dto.setYear(year);
            dto.setLatitude(latitude);
            dto.setLongitude(longitude);

            return dto;
        } catch (Exception e) {
            log.warn("No se pudo interpretar la fila GECOR {}: {}", rowCount, e.getMessage());
            return null;
        }
    }

    private String cleanValue(String text) {
        return text != null ? text.trim() : "";
    }

    private String detectDelimiter(String header) {
        return header.contains(";") ? ";" : ",";
    }

    private Map<String, Integer> indexHeader(String[] header) {
        Map<String, Integer> indexes = new HashMap<>();
        for (int index = 0; index < header.length; index++) {
            String name = cleanValue(header[index]).replace("\uFEFF", "").toUpperCase(Locale.ROOT);
            indexes.put(name, index);
        }
        return indexes;
    }

    private String valueAt(String[] columns, Map<String, Integer> indexes, String name) {
        Integer index = indexes.get(name);
        return index == null || index >= columns.length ? "" : cleanValue(columns[index]);
    }

    private String[] splitCsvLine(String line, String delimiter) {
        List<String> values = new ArrayList<>();
        StringBuilder value = new StringBuilder();
        boolean quoted = false;

        for (int index = 0; index < line.length(); index++) {
            char current = line.charAt(index);
            if (current == '"') {
                if (quoted && index + 1 < line.length() && line.charAt(index + 1) == '"') {
                    value.append('"');
                    index++;
                } else {
                    quoted = !quoted;
                }
            } else if (!quoted && line.startsWith(delimiter, index)) {
                values.add(value.toString().trim());
                value.setLength(0);
                index += delimiter.length() - 1;
            } else {
                value.append(current);
            }
        }
        values.add(value.toString().trim());
        return values.toArray(new String[0]);
    }

    private Double parseCoordinate(String value, double minimum, double maximum) {
        if (value.isBlank()) return null;
        try {
            double coordinate = Double.parseDouble(value.replace(",", "."));
            return coordinate >= minimum && coordinate <= maximum ? coordinate : null;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private boolean looksLikeSwappedMalagaCoordinates(Double latitude, Double longitude) {
        return latitude != null && longitude != null
                && latitude < 5 && latitude > -10
                && longitude > 30 && longitude < 45;
    }

    private Double normalizeGecorLatitude(Double latitude, Double longitude) {
        if (latitude != null && longitude != null
                && latitude >= 37.0 && latitude <= 37.3
                && longitude >= -4.7 && longitude <= -4.2) {
            return latitude - GECOR_MALAGA_LATITUDE_OFFSET;
        }
        return latitude;
    }

    private LocalDate parseDate(String value, int year) {
        if (value.length() >= 10) {
            try {
                return LocalDate.parse(value.substring(0, 10));
            } catch (java.time.format.DateTimeParseException ignored) {
                // Se usa el año del dataset si la fecha externa no es ISO.
            }
        }
        return LocalDate.of(year, 1, 1);
    }

    private String buildDescription(String address, String type, String priority, String registeredAt) {
        List<String> parts = new ArrayList<>();
        if (!type.isBlank()) parts.add(type);
        if (!address.isBlank()) parts.add(address);
        if (!priority.isBlank()) parts.add("Prioridad: " + priority);
        if (!registeredAt.isBlank()) parts.add("Registrada: " + registeredAt);
        return String.join(" · ", parts);
    }
}
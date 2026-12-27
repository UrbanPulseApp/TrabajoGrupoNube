package com.urbanpulse.context.external.opendata;

import com.urbanpulse.context.entity.UrbanAsset;
import com.urbanpulse.context.enums.UrbanAssetType;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
class BusStopAdapter implements DatasetAdapter {

    private static final String CODE = "stop_code";
    private static final String NAME = "stop_name";
    private static final String LATITUDE = "stop_lat";
    private static final String LONGITUDE = "stop_lon";
    private static final CSVFormat FORMAT = CSVFormat.DEFAULT.builder()
            .setHeader()
            .setSkipHeaderRecord(true)
            .setIgnoreEmptyLines(true)
            .setTrim(true)
            .build();

    @Override
    public OpenDataSource getSource() {
        return OpenDataSource.MALAGA_BUS_STOPS;
    }

    @Override
    public ParsedDataset parse(byte[] content, Instant ingestedAt) {
        Map<String, UrbanAsset> stops = new LinkedHashMap<>();
        int rejected = 0;
        try (CSVParser parser = FORMAT.parse(new StringReader(decode(content)))) {
            if (!parser.getHeaderNames().containsAll(List.of(CODE, NAME, LATITUDE, LONGITUDE))) {
                throw new OpenDataException("The bus stop CSV does not have the expected columns");
            }
            for (CSVRecord record : parser.getRecords()) {
                UrbanAsset stop = toStop(record, ingestedAt);
                if (stop == null || stops.putIfAbsent(stop.getExternalId(), stop) != null) {
                    rejected++;
                }
            }
        } catch (IOException | IllegalArgumentException | IllegalStateException exception) {
            throw new OpenDataException("The bus stop CSV cannot be read", exception);
        }
        return ParsedDataset.ofAssets(stops.values(), rejected);
    }

    private UrbanAsset toStop(CSVRecord record, Instant ingestedAt) {
        if (!record.isConsistent()) {
            return null;
        }
        String code = record.get(CODE);
        String name = record.get(NAME);
        double latitude;
        double longitude;
        try {
            latitude = Double.parseDouble(record.get(LATITUDE));
            longitude = Double.parseDouble(record.get(LONGITUDE));
        } catch (NumberFormatException exception) {
            return null;
        }
        if (code.isEmpty() || code.length() > 100 || name.length() > 200
                || !MalagaBounds.contains(latitude, longitude)) {
            return null;
        }
        return new UrbanAsset(getSource().name(), code, UrbanAssetType.BUS_STOP, name.isEmpty() ? null : name,
                latitude, longitude, ingestedAt);
    }

    private static String decode(byte[] content) {
        try {
            String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(content)).toString();
            return text.startsWith("\uFEFF") ? text.substring(1) : text;
        } catch (CharacterCodingException exception) {
            throw new OpenDataException("The bus stop CSV is not UTF-8", exception);
        }
    }
}

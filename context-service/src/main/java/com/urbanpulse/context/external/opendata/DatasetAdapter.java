package com.urbanpulse.context.external.opendata;

import java.time.Instant;

public interface DatasetAdapter {

    OpenDataSource getSource();

    ParsedDataset parse(byte[] content, Instant ingestedAt);
}

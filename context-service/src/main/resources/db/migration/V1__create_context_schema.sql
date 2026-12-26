-- Normalized external context model (ADR-30). Runs as context_owner.
-- Plain PostgreSQL 16, without a spatial extension: areas are stored as GeoJSON and coordinates as
-- WGS84 (EPSG:4326) degrees; the service does the spatial calculations in Java (ADR-30, position 2).

CREATE TABLE urban_areas (
    id          uuid         PRIMARY KEY,
    source      varchar(50)  NOT NULL,
    external_id varchar(100) NOT NULL,
    type        varchar(20)  NOT NULL,
    name        varchar(200) NOT NULL,
    boundary    text         NOT NULL, -- GeoJSON geometry, longitude first
    ingested_at timestamptz  NOT NULL,
    CONSTRAINT uk_urban_areas_natural_key UNIQUE (source, type, external_id),
    CONSTRAINT ck_urban_areas_type CHECK (type IN ('BARRIO', 'DISTRITO')),
    CONSTRAINT ck_urban_areas_boundary
        CHECK ((boundary::jsonb ->> 'type') IS NOT NULL
            AND (boundary::jsonb ->> 'type') IN ('Polygon', 'MultiPolygon'))
);

CREATE TABLE urban_assets (
    id          uuid             PRIMARY KEY,
    source      varchar(50)      NOT NULL,
    external_id varchar(100)     NOT NULL,
    type        varchar(30)      NOT NULL,
    name        varchar(200)     NULL,
    latitude    double precision NOT NULL,
    longitude   double precision NOT NULL,
    metadata    jsonb            NOT NULL DEFAULT '{}'::jsonb,
    ingested_at timestamptz      NOT NULL,
    CONSTRAINT uk_urban_assets_natural_key UNIQUE (source, external_id),
    CONSTRAINT ck_urban_assets_type CHECK (type IN ('BUS_STOP', 'TRAFFIC_LIGHT')),
    CONSTRAINT ck_urban_assets_coordinates
        CHECK (latitude BETWEEN -90 AND 90 AND longitude BETWEEN -180 AND 180)
);
-- Bounding box prefilter of the nearby assets query (#127).
CREATE INDEX idx_urban_assets_coordinates ON urban_assets (latitude, longitude);

CREATE TABLE weather_stations (
    id         uuid             PRIMARY KEY,
    aemet_code varchar(20)      NOT NULL,
    name       varchar(200)     NOT NULL,
    latitude   double precision NOT NULL,
    longitude  double precision NOT NULL,
    updated_at timestamptz      NOT NULL,
    CONSTRAINT uk_weather_stations_aemet_code UNIQUE (aemet_code),
    CONSTRAINT ck_weather_stations_coordinates
        CHECK (latitude BETWEEN -90 AND 90 AND longitude BETWEEN -180 AND 180)
);

CREATE TABLE external_observations (
    id          uuid             PRIMARY KEY,
    station_id  uuid             NOT NULL,
    metric      varchar(30)      NOT NULL,
    value       double precision NOT NULL,
    unit        varchar(20)      NOT NULL,
    observed_at timestamptz      NOT NULL,
    ingested_at timestamptz      NOT NULL,
    quality     varchar(50)      NULL,
    CONSTRAINT fk_external_observations_station
        FOREIGN KEY (station_id) REFERENCES weather_stations (id),
    CONSTRAINT uk_external_observations_natural_key UNIQUE (station_id, metric, observed_at),
    CONSTRAINT ck_external_observations_metric
        CHECK (metric IN ('TEMPERATURE', 'PRECIPITATION', 'HUMIDITY', 'WIND_SPEED'))
);

CREATE TABLE source_sync_states (
    id               uuid         PRIMARY KEY,
    source           varchar(50)  NOT NULL,
    last_attempt_at  timestamptz  NULL,
    last_success_at  timestamptz  NULL,
    resource_version varchar(255) NULL,
    result           varchar(20)  NOT NULL,
    valid_records    integer      NOT NULL DEFAULT 0,
    rejected_records integer      NOT NULL DEFAULT 0,
    CONSTRAINT uk_source_sync_states_source UNIQUE (source),
    CONSTRAINT ck_source_sync_states_result CHECK (result IN ('PENDING', 'SUCCESS', 'FAILURE'))
);

-- The application reads and writes data, but cannot change the schema.
GRANT SELECT, INSERT, UPDATE, DELETE
    ON urban_areas, urban_assets, weather_stations, external_observations, source_sync_states
    TO context_app;

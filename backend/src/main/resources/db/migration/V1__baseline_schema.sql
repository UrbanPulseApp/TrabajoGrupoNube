-- Baseline of the monolith schema (issue #110, ADR-19).
-- Reproduces exactly the schema that Hibernate generated with ddl-auto=update before Flyway
-- was introduced, including its generated constraint names, so that existing development
-- databases can be baselined at version 1 without changes (spring.flyway.baseline-on-migrate).
-- Plain PostgreSQL SQL with no tool-specific syntax. Never edit this file once merged:
-- every schema change goes in a new V<n>__description.sql migration.

CREATE TABLE users (
    id                uuid                   NOT NULL,
    active            boolean                NOT NULL,
    created_at        timestamp without time zone NOT NULL,
    email             character varying(150) NOT NULL,
    external_identity character varying(255),
    name              character varying(100) NOT NULL,
    password          character varying(255),
    role              character varying(255) NOT NULL,
    CONSTRAINT users_pkey PRIMARY KEY (id),
    CONSTRAINT uk_6dotkott2kjsp8vw4d0m25fb7 UNIQUE (email)
);

CREATE TABLE incidents (
    id          uuid                   NOT NULL,
    category    character varying(255),
    created_at  timestamp without time zone NOT NULL,
    description text                   NOT NULL,
    latitude    double precision       NOT NULL,
    longitude   double precision       NOT NULL,
    status      character varying(255) NOT NULL,
    title       character varying(255) NOT NULL,
    CONSTRAINT incidents_pkey PRIMARY KEY (id)
);

CREATE TABLE assignments (
    id            uuid                   NOT NULL,
    assigned_at   timestamp without time zone NOT NULL,
    completed_at  timestamp without time zone,
    department    character varying(255) NOT NULL,
    incident_id   uuid                   NOT NULL,
    notes         text,
    status        character varying(255) NOT NULL,
    team_id       uuid,
    technician_id uuid,
    CONSTRAINT assignments_pkey PRIMARY KEY (id)
);

CREATE TABLE status_changes (
    id              uuid                   NOT NULL,
    actor_id        uuid,
    changed_at      timestamp without time zone NOT NULL,
    incident_id     uuid                   NOT NULL,
    new_status      character varying(255) NOT NULL,
    previous_status character varying(255),
    reason          text,
    CONSTRAINT status_changes_pkey PRIMARY KEY (id)
);

CREATE TABLE attachments (
    id                   uuid                    NOT NULL,
    cloudinary_asset_id  character varying(255),
    cloudinary_public_id character varying(255),
    content_type         character varying(255)  NOT NULL,
    created_at           timestamp without time zone NOT NULL,
    filename             character varying(255)  NOT NULL,
    image_height         integer,
    image_width          integer,
    secure_url           character varying(2048),
    size                 bigint                  NOT NULL,
    storage_location     character varying(255)  NOT NULL,
    storage_provider     character varying(20),
    incident_id          uuid                    NOT NULL,
    uploader_id          uuid,
    CONSTRAINT attachments_pkey PRIMARY KEY (id),
    CONSTRAINT fktgx0akkjrb2m42s7x9y3he0kb FOREIGN KEY (incident_id) REFERENCES incidents (id),
    CONSTRAINT fkr60r9lnkb1bv66bqanw3vb4ne FOREIGN KEY (uploader_id) REFERENCES users (id)
);

CREATE TABLE attachment_upload_reservations (
    public_id          character varying(255)  NOT NULL,
    cleanup_attempts   integer                 NOT NULL,
    expires_at         timestamp without time zone NOT NULL,
    last_cleanup_error character varying(1000),
    incident_id        uuid                    NOT NULL,
    CONSTRAINT attachment_upload_reservations_pkey PRIMARY KEY (public_id),
    CONSTRAINT fkohkqes5yietajk28kkshabwhw FOREIGN KEY (incident_id) REFERENCES incidents (id)
);

CREATE TABLE notifications (
    id          uuid                   NOT NULL,
    created_at  timestamp without time zone NOT NULL,
    message     text                   NOT NULL,
    is_read     boolean                NOT NULL,
    read_at     timestamp without time zone,
    title       character varying(255) NOT NULL,
    type        character varying(255) NOT NULL,
    incident_id uuid,
    user_id     uuid                   NOT NULL,
    CONSTRAINT notifications_pkey PRIMARY KEY (id),
    CONSTRAINT fkojwtkongeaulotyu0jyc7fc5f FOREIGN KEY (incident_id) REFERENCES incidents (id),
    CONSTRAINT fk9y21adhxn0ayjhfocscqox7bh FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE TABLE urban_contexts (
    incident_id     uuid                   NOT NULL,
    address         character varying(255),
    captured_at     timestamp without time zone NOT NULL,
    district        character varying(255),
    neighborhood    character varying(255),
    traffic_status  character varying(255),
    weather_summary character varying(255),
    CONSTRAINT urban_contexts_pkey PRIMARY KEY (incident_id)
);

CREATE TABLE external_observations (
    id                    uuid                   NOT NULL,
    ingestion_timestamp   timestamp without time zone NOT NULL,
    metric_name           character varying(255),
    observation_timestamp timestamp without time zone NOT NULL,
    quality_score         double precision,
    source                character varying(255) NOT NULL,
    unit                  character varying(255),
    value                 double precision,
    urban_context_id      uuid,
    CONSTRAINT external_observations_pkey PRIMARY KEY (id),
    CONSTRAINT fk6qgif0m21dupardprnx8g3wm3 FOREIGN KEY (urban_context_id) REFERENCES urban_contexts (incident_id)
);

CREATE TABLE urban_assets (
    id        character varying(255) NOT NULL,
    latitude  double precision       NOT NULL,
    longitude double precision       NOT NULL,
    metadata  text,
    source    character varying(255),
    type      character varying(255) NOT NULL,
    CONSTRAINT urban_assets_pkey PRIMARY KEY (id)
);

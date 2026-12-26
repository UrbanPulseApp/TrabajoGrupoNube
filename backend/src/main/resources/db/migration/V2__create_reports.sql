-- Citizen reports separated from the normalized incident (issue #116, ADR-25).
-- Every existing incident gets its own report, without author and without grouping (D-F3-05).
-- The whole script can run again without duplicating reports.

CREATE TABLE IF NOT EXISTS reports (
    id          uuid                   NOT NULL,
    category    character varying(255),
    created_at  timestamp without time zone NOT NULL,
    description text                   NOT NULL,
    incident_id uuid                   NOT NULL,
    latitude    double precision       NOT NULL,
    link_type   character varying(255) NOT NULL,
    longitude   double precision       NOT NULL,
    reporter_id uuid,
    CONSTRAINT reports_pkey PRIMARY KEY (id),
    CONSTRAINT fk_reports_incident FOREIGN KEY (incident_id) REFERENCES incidents (id)
);

CREATE INDEX IF NOT EXISTS idx_reports_incident_id ON reports (incident_id);

ALTER TABLE incidents ADD COLUMN IF NOT EXISTS report_count integer;
ALTER TABLE incidents ADD COLUMN IF NOT EXISTS last_reported_at timestamp without time zone;

INSERT INTO reports (id, incident_id, reporter_id, description, category, latitude, longitude, link_type, created_at)
SELECT gen_random_uuid(), i.id, NULL, i.description, i.category, i.latitude, i.longitude, 'ORIGINAL', i.created_at
FROM incidents i
WHERE NOT EXISTS (SELECT 1 FROM reports r WHERE r.incident_id = i.id);

UPDATE incidents
SET report_count = 1,
    last_reported_at = created_at
WHERE report_count IS NULL;

ALTER TABLE incidents ALTER COLUMN report_count SET NOT NULL;
ALTER TABLE incidents ALTER COLUMN last_reported_at SET NOT NULL;

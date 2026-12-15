-- Immutable audit log (ADR-36). Columns follow the event envelope of ADR-34.
-- Plain PostgreSQL SQL with no tool-specific syntax, so the migration tool can change (#110).
-- Runs as audit_owner; the service role audit_app may only INSERT and SELECT.

CREATE TABLE audit_events (
    event_id       uuid         PRIMARY KEY,
    event_type     varchar(100) NOT NULL,
    schema_version integer      NOT NULL,
    incident_id    uuid         NULL,      -- account events have no incident
    actor_id       uuid         NULL,
    actor_role     varchar(30)  NULL,
    occurred_at    timestamptz  NOT NULL,
    received_at    timestamptz  NOT NULL DEFAULT now(),
    correlation_id varchar(100) NULL,
    payload        jsonb        NOT NULL
);

CREATE INDEX idx_audit_events_incident_occurred ON audit_events (incident_id, occurred_at);
CREATE INDEX idx_audit_events_actor_occurred ON audit_events (actor_id, occurred_at);
CREATE INDEX idx_audit_events_type_occurred ON audit_events (event_type, occurred_at);

-- Insert-only: no UPDATE, DELETE or TRUNCATE for the service role.
REVOKE ALL ON audit_events FROM PUBLIC;
GRANT INSERT, SELECT ON audit_events TO audit_app;

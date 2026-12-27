-- Projection with one row per status an incident goes through (ADR-36), used to compute the
-- time spent in each status without scanning the whole audit log.
-- Plain PostgreSQL SQL (ADR-19). Runs as audit_owner.

CREATE TABLE incident_status_history (
    id               uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    incident_id      uuid        NOT NULL,
    status           varchar(30) NOT NULL,
    entered_at       timestamptz NOT NULL,
    exited_at        timestamptz NULL,      -- null while the incident is still in this status
    duration_seconds bigint      NULL,      -- null until the incident leaves this status
    entered_event_id uuid        NOT NULL,  -- audit_events.event_id that opened this row
    exited_event_id  uuid        NULL,      -- audit_events.event_id that closed this row
    -- Events may be delivered more than once (ADR-35): the same event never opens two rows.
    CONSTRAINT uq_incident_status_history_entered_event UNIQUE (entered_event_id)
);

CREATE INDEX idx_incident_status_history_incident_entered ON incident_status_history (incident_id, entered_at);
CREATE INDEX idx_incident_status_history_status_entered ON incident_status_history (status, entered_at);

-- Unlike audit_events, this is derived data and not the audit record itself, so the service role
-- may change it: UPDATE closes a row when the incident leaves the status (ADR-36), and DELETE
-- allows rebuilding the projection from audit_events if it gets corrupted.
GRANT SELECT, INSERT, UPDATE, DELETE ON incident_status_history TO audit_app;

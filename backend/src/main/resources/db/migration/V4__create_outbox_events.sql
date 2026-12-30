-- Outbox of the audit events (issue #115, ADR-35). Each event is stored in the same transaction as the
-- change it describes and is published to the broker afterwards, so neither can exist without the other.

CREATE TABLE outbox_events (
    id              uuid                     PRIMARY KEY,
    event_id        uuid                     NOT NULL UNIQUE,
    event_type      varchar(100)             NOT NULL,
    exchange        varchar(100)             NOT NULL,
    routing_key     varchar(100)             NOT NULL,
    -- Full envelope of ADR-34, exactly what is sent to the broker.
    payload         jsonb                    NOT NULL,
    created_at      timestamptz              NOT NULL DEFAULT now(),
    -- NULL while the event is pending.
    published_at    timestamptz              NULL,
    attempts        integer                  NOT NULL DEFAULT 0,
    next_attempt_at timestamptz              NOT NULL DEFAULT now(),
    last_error      varchar(500)             NULL
);

-- Only the pending events are indexed: they are few, while the published ones pile up until the purge.
CREATE INDEX idx_outbox_events_pending ON outbox_events (created_at) WHERE published_at IS NULL;

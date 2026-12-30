-- Merge and split of incidents and grouping suggestions (issue #118, ADR-26 and ADR-27).

-- Incident that absorbed this one, only for the MERGED ones.
ALTER TABLE incidents ADD COLUMN merged_into_incident_id uuid;
ALTER TABLE incidents ADD CONSTRAINT fk_incidents_merged_into
    FOREIGN KEY (merged_into_incident_id) REFERENCES incidents (id);

-- Optimistic locking: two operations on the same incident cannot overwrite each other.
ALTER TABLE incidents ADD COLUMN version bigint NOT NULL DEFAULT 0;

-- Suggestions that an operator reviewed and discarded, so that the same pair is not suggested again.
CREATE TABLE grouping_dismissals (
    id                    uuid                        NOT NULL,
    incident_id           uuid                        NOT NULL,
    candidate_incident_id uuid                        NOT NULL,
    actor_id              uuid,
    dismissed_at          timestamp without time zone NOT NULL,
    CONSTRAINT grouping_dismissals_pkey PRIMARY KEY (id),
    CONSTRAINT uk_grouping_dismissals_pair UNIQUE (incident_id, candidate_incident_id),
    CONSTRAINT fk_grouping_dismissals_incident FOREIGN KEY (incident_id) REFERENCES incidents (id),
    CONSTRAINT fk_grouping_dismissals_candidate FOREIGN KEY (candidate_incident_id) REFERENCES incidents (id)
);

CREATE INDEX idx_grouping_dismissals_candidate ON grouping_dismissals (candidate_incident_id);

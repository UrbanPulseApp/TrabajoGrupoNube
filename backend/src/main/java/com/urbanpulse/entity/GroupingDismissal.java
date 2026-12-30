package com.urbanpulse.entity;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;
import java.time.LocalDateTime;
import java.util.UUID;

/** An operator decided that two incidents are different problems, so they are not suggested again (ADR-26). */
@Entity
@Table(name = "grouping_dismissals")
public class GroupingDismissal {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID incidentId;

    @Column(nullable = false, updatable = false)
    private UUID candidateIncidentId;

    // Null when the authenticated user cannot be found in the user store, as in StatusChange.
    @Column(updatable = false)
    private UUID actorId;

    @Column(nullable = false, updatable = false)
    private LocalDateTime dismissedAt;

    protected GroupingDismissal() {
    }

    public GroupingDismissal(UUID incidentId, UUID candidateIncidentId, UUID actorId, LocalDateTime dismissedAt) {
        this.incidentId = incidentId;
        this.candidateIncidentId = candidateIncidentId;
        this.actorId = actorId;
        this.dismissedAt = dismissedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getIncidentId() {
        return incidentId;
    }

    public UUID getCandidateIncidentId() {
        return candidateIncidentId;
    }

    public UUID getActorId() {
        return actorId;
    }

    public LocalDateTime getDismissedAt() {
        return dismissedAt;
    }
}

package com.urbanpulse.audit.service;

import com.urbanpulse.audit.domain.IncidentStatusEvent;
import com.urbanpulse.audit.domain.IncidentStatusPeriod;
import com.urbanpulse.audit.repository.IncidentStatusHistoryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// Maintains incident_status_history, the time each incident spent in each status (ADR-36).
//
// The whole incident is recalculated from audit_events on every status event, instead of updating
// only the last row. An incident has few events, and this way the result does not depend on the
// arrival order and an incident can go through the same status several times.
//
// CONCURRENCY: this relies on a single consumer (spring.rabbitmq.listener.simple.concurrency=1).
// With more consumers, or more instances of the service, two transactions could rebuild the same
// incident at once without seeing each other's event, and one of the two would be missing in the
// projection. The rebuild would then have to be serialized per incident, for example with
// pg_advisory_xact_lock on the incident id before storing the event.
@Service
public class IncidentStatusProjectionService {

    private final IncidentStatusHistoryRepository repository;

    public IncidentStatusProjectionService(IncidentStatusHistoryRepository repository) {
        this.repository = repository;
    }

    // MANDATORY: it must run in the transaction that stores the event, so the event and its
    // projection are committed together or not at all.
    @Transactional(propagation = Propagation.MANDATORY)
    public void rebuildIncident(UUID incidentId) {
        repository.deleteByIncidentId(incidentId);
        repository.insertAll(replay(incidentId, repository.findStatusEvents(incidentId)));
    }

    // Each event closes the open status, if any, and opens the next one.
    private List<IncidentStatusPeriod> replay(UUID incidentId, List<IncidentStatusEvent> events) {
        List<IncidentStatusPeriod> periods = new ArrayList<>();
        IncidentStatusPeriod open = null;
        for (IncidentStatusEvent event : events) {
            if (open != null) {
                open.close(event);
            }
            open = new IncidentStatusPeriod(incidentId, event);
            periods.add(open);
        }
        return periods;
    }
}

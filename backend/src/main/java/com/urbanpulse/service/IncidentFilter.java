package com.urbanpulse.service;

import com.urbanpulse.enums.AssignmentStatus;
import com.urbanpulse.enums.IncidentStatus;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Validated and normalized filters: two requests that mean the same produce the same values. Built by
 * {@link IncidentFilterResolver}; an absent filter is an empty set or null.
 */
public final class IncidentFilter {

    /** Value of the district filter that selects the incidents without a known district. */
    public static final String NO_DISTRICT = "none";

    private final Set<IncidentStatus> statuses;
    private final Set<String> categories;
    private final String district;
    private final String text;
    private final LocalDateTime from;
    private final LocalDateTime to;
    private final UUID technicianId;
    private final Set<AssignmentStatus> assignmentStatuses;
    private final Integer minReports;

    IncidentFilter(Collection<IncidentStatus> statuses, Collection<String> categories, String district,
                   String text, LocalDateTime from, LocalDateTime to, UUID technicianId, Integer minReports) {
        this(statuses, categories, district, text, from, to, technicianId,
                EnumSet.of(AssignmentStatus.ACTIVE), minReports);
    }

    private IncidentFilter(Collection<IncidentStatus> statuses, Collection<String> categories, String district,
                           String text, LocalDateTime from, LocalDateTime to, UUID technicianId,
                           Set<AssignmentStatus> assignmentStatuses, Integer minReports) {
        this.statuses = statuses.isEmpty() ? Collections.emptySet()
                : Collections.unmodifiableSet(EnumSet.copyOf(statuses));
        this.categories = Collections.unmodifiableSet(new TreeSet<>(categories));
        this.district = district;
        this.text = text;
        this.from = from;
        this.to = to;
        this.technicianId = technicianId;
        this.assignmentStatuses = Collections.unmodifiableSet(assignmentStatuses);
        this.minReports = minReports;
    }

    /**
     * The same incidents whatever their status is now. "Assigned to me" then includes the assignments
     * already completed, or the finished work of a technician would never count.
     */
    IncidentFilter regardlessOfStatus() {
        return new IncidentFilter(Collections.emptySet(), categories, district, text, from, to, technicianId,
                EnumSet.of(AssignmentStatus.ACTIVE, AssignmentStatus.COMPLETED), minReports);
    }

    IncidentFilter regardlessOfDates() {
        return new IncidentFilter(statuses, categories, district, text, null, null, technicianId,
                assignmentStatuses, minReports);
    }

    IncidentFilter regardlessOfTechnician() {
        return new IncidentFilter(statuses, categories, district, text, from, to, null,
                assignmentStatuses, minReports);
    }

    public Set<IncidentStatus> getStatuses() { return statuses; }
    /** Lowercase categories. */
    public Set<String> getCategories() { return categories; }
    /** Lowercase district, {@link #NO_DISTRICT} or null. */
    public String getDistrict() { return district; }
    /** Lowercase text or null. */
    public String getText() { return text; }
    public LocalDateTime getFrom() { return from; }
    public LocalDateTime getTo() { return to; }
    /** Technician with an assignment in one of {@link #getAssignmentStatuses()} ("assigned to me") or null. */
    public UUID getTechnicianId() { return technicianId; }
    public Set<AssignmentStatus> getAssignmentStatuses() { return assignmentStatuses; }
    public Integer getMinReports() { return minReports; }
}

package com.urbanpulse.dto;

import com.urbanpulse.enums.AssignmentStatus;
import com.urbanpulse.enums.IncidentStatus;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Indicators of the municipal panel for the common filters (D-F1-02, ADR-23). */
public class DashboardSummaryResponse {

    private long total;
    private long active;
    private Map<IncidentStatus, Long> byStatus = new EnumMap<>(IncidentStatus.class);
    private List<GroupCount> byCategory = new ArrayList<>();
    private List<GroupCount> byDistrict = new ArrayList<>();
    private long created;
    private long resolved;
    private Double averageHoursToValidation;
    private Double averageHoursToResolution;
    private List<ReportedIncidentResponse> mostReported = new ArrayList<>();
    private Map<AssignmentStatus, Long> myAssignments;
    private LocalDateTime calculatedAt;

    public long getTotal() { return total; }
    public void setTotal(long total) { this.total = total; }
    public long getActive() { return active; }
    public void setActive(long active) { this.active = active; }
    public Map<IncidentStatus, Long> getByStatus() { return byStatus; }
    public void setByStatus(Map<IncidentStatus, Long> byStatus) { this.byStatus = byStatus; }
    public List<GroupCount> getByCategory() { return byCategory; }
    public void setByCategory(List<GroupCount> byCategory) { this.byCategory = byCategory; }
    public List<GroupCount> getByDistrict() { return byDistrict; }
    public void setByDistrict(List<GroupCount> byDistrict) { this.byDistrict = byDistrict; }
    public long getCreated() { return created; }
    public void setCreated(long created) { this.created = created; }
    public long getResolved() { return resolved; }
    public void setResolved(long resolved) { this.resolved = resolved; }
    public Double getAverageHoursToValidation() { return averageHoursToValidation; }
    public void setAverageHoursToValidation(Double hours) { this.averageHoursToValidation = hours; }
    public Double getAverageHoursToResolution() { return averageHoursToResolution; }
    public void setAverageHoursToResolution(Double hours) { this.averageHoursToResolution = hours; }
    public List<ReportedIncidentResponse> getMostReported() { return mostReported; }
    public void setMostReported(List<ReportedIncidentResponse> mostReported) { this.mostReported = mostReported; }
    /** Assignments of the technician of the session by status; null for the other roles. */
    public Map<AssignmentStatus, Long> getMyAssignments() { return myAssignments; }
    public void setMyAssignments(Map<AssignmentStatus, Long> myAssignments) { this.myAssignments = myAssignments; }
    public LocalDateTime getCalculatedAt() { return calculatedAt; }
    public void setCalculatedAt(LocalDateTime calculatedAt) { this.calculatedAt = calculatedAt; }
}

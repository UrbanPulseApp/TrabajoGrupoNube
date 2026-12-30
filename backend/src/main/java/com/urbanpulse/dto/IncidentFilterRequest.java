package com.urbanpulse.dto;

import com.urbanpulse.enums.IncidentStatus;
import io.swagger.v3.oas.annotations.Parameter;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Query parameters shared by the incident list, the map and the panel indicators (D-F1-02, ADR-23).
 * Every filter is optional and they are combined with AND.
 */
public class IncidentFilterRequest {

    @Parameter(description = "One or more statuses")
    private List<IncidentStatus> status;

    @Parameter(description = "One or more categories, ignoring case")
    private List<String> category;

    @Parameter(description = "District name, or NONE for the incidents without a known district")
    private String district;

    @Parameter(description = "Text to search in the title and the description")
    private String q;

    @Parameter(description = "Created at or after this date")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private LocalDateTime from;

    @Parameter(description = "Created at or before this date")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private LocalDateTime to;

    @Parameter(description = "Only the incidents assigned to the user of the session (municipal staff)")
    private Boolean assignedToMe;

    @Parameter(description = "Minimum number of people who reported the incident")
    private Integer minReports;

    public List<IncidentStatus> getStatus() { return status; }
    public void setStatus(List<IncidentStatus> status) { this.status = status; }
    public List<String> getCategory() { return category; }
    public void setCategory(List<String> category) { this.category = category; }
    public String getDistrict() { return district; }
    public void setDistrict(String district) { this.district = district; }
    public String getQ() { return q; }
    public void setQ(String q) { this.q = q; }
    public LocalDateTime getFrom() { return from; }
    public void setFrom(LocalDateTime from) { this.from = from; }
    public LocalDateTime getTo() { return to; }
    public void setTo(LocalDateTime to) { this.to = to; }
    public Boolean getAssignedToMe() { return assignedToMe; }
    public void setAssignedToMe(Boolean assignedToMe) { this.assignedToMe = assignedToMe; }
    public Integer getMinReports() { return minReports; }
    public void setMinReports(Integer minReports) { this.minReports = minReports; }
}

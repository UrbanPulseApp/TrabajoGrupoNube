package com.urbanpulse.dto;

import java.util.List;

/** Incidents of the visible area of the map and whether some of them were left out (ADR-24). */
public class MapIncidentsResponse {

    private final List<MapIncidentResponse> items;
    private final long totalInBounds;
    private final boolean truncated;

    public MapIncidentsResponse(List<MapIncidentResponse> items, long totalInBounds) {
        this.items = items;
        this.totalInBounds = totalInBounds;
        this.truncated = totalInBounds > items.size();
    }

    public List<MapIncidentResponse> getItems() { return items; }
    public long getTotalInBounds() { return totalInBounds; }
    public boolean isTruncated() { return truncated; }
}

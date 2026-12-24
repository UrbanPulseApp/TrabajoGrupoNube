package com.urbanpulse.dto;

import java.util.UUID;

/**
 * Technician that can receive an assignment (RF11). It deliberately has no email or role: the
 * assignment form only needs to identify and name the person.
 */
public class TechnicianResponse {

    private UUID id;
    private String name;

    public TechnicianResponse() {
    }

    public TechnicianResponse(UUID id, String name) {
        this.id = id;
        this.name = name;
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
}

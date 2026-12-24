package com.urbanpulse.dto;

import com.urbanpulse.enums.Role;

/** Role available in the demo login. It deliberately has no name, email or password. */
public class DemoAccountResponse {

    private Role role;

    public DemoAccountResponse() {
    }

    public DemoAccountResponse(Role role) {
        this.role = role;
    }

    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }
}

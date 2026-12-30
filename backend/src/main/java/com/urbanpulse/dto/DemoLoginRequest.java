package com.urbanpulse.dto;

import com.urbanpulse.enums.Role;

import javax.validation.constraints.NotNull;

/** Role to log in with through the demo login. */
public class DemoLoginRequest {

    @NotNull(message = "El rol es obligatorio")
    private Role role;

    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }
}

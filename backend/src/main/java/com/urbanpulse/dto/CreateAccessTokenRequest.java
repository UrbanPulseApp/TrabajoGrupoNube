package com.urbanpulse.dto;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;

/** Request of a user access token for a microservice (ADR-17). */
public class CreateAccessTokenRequest {

    @NotBlank(message = "La audiencia es obligatoria")
    @Size(max = 64, message = "La audiencia no puede superar 64 caracteres")
    private String audience;

    public String getAudience() { return audience; }
    public void setAudience(String audience) { this.audience = audience; }
}

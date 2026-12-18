package com.urbanpulse.controller;

import com.urbanpulse.dto.AccessTokenResponse;
import com.urbanpulse.dto.CreateAccessTokenRequest;
import com.urbanpulse.security.token.AccessTokenIssuer;
import com.urbanpulse.security.token.IssuedToken;
import com.urbanpulse.security.token.TokenAudience;
import com.urbanpulse.service.AuthenticatedActor;
import com.urbanpulse.service.CurrentUserProvider;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.validation.Valid;
import java.time.Duration;
import java.time.Instant;

/**
 * Exchanges the session of the SPA for a short-lived access token for a microservice (ADR-17).
 *
 * <p>Protected like any other write: it needs the session cookie and the CSRF token, so another
 * website cannot obtain a token on behalf of the user. The role in the token is read from the
 * database at this moment, so a role change takes effect with the next token.
 */
@RestController
@RequestMapping("/api/auth/tokens")
public class AccessTokenController {

    private final AccessTokenIssuer issuer;
    private final CurrentUserProvider currentUserProvider;

    public AccessTokenController(AccessTokenIssuer issuer, CurrentUserProvider currentUserProvider) {
        this.issuer = issuer;
        this.currentUserProvider = currentUserProvider;
    }

    @PostMapping
    public ResponseEntity<AccessTokenResponse> create(@Valid @RequestBody CreateAccessTokenRequest request) {
        TokenAudience audience = TokenAudience.fromValue(request.getAudience().trim())
                .orElseThrow(() -> new IllegalArgumentException("Audiencia desconocida: " + request.getAudience()));
        AuthenticatedActor actor = currentUserProvider.getCurrentActor()
                .orElseThrow(() -> new AccessDeniedException("The session does not belong to a stored user"));

        IssuedToken token = issuer.issueUserToken(actor, audience);
        long expiresIn = Math.max(0, Duration.between(Instant.now(), token.getExpiresAt()).getSeconds());

        // A credential must not be stored by the browser or any intermediate cache.
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header("Pragma", "no-cache")
                .body(new AccessTokenResponse(token.getValue(), expiresIn, token.getExpiresAt(),
                        audience.getValue()));
    }
}

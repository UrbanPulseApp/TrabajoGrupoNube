package com.urbanpulse.audit.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanpulse.audit.api.dto.ApiError;
import com.urbanpulse.audit.security.JwtValidation;
import com.urbanpulse.audit.security.TokenClaims;
import com.urbanpulse.audit.tracing.RequestId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configuration.WebSecurityConfigurerAdapter;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

// Validates the access tokens issued by the monolith (ADR-17) and authorizes by role (ADR-37).
// The service has no users, passwords or sessions of its own.
// Not loaded by the rebuild-projections task, which runs without an HTTP server.
@Configuration
@EnableWebSecurity
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class SecurityConfiguration extends WebSecurityConfigurerAdapter {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfiguration.class);

    private final ObjectMapper objectMapper;

    public SecurityConfiguration(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    // A missing key only disables the query API: the service keeps consuming events, which must not
    // be lost. A malformed key stops the startup, so the configuration error is noticed immediately.
    // Same criteria as the monolith with JWT_PRIVATE_KEY.
    @Bean
    public JwtDecoder jwtDecoder(@Value("${urbanpulse.security.tokens.public-key:}") String publicKeys) {
        if (publicKeys.trim().isEmpty()) {
            log.warn("JWT_PUBLIC_KEY is not set: the service cannot validate access tokens and rejects all of them.");
            return token -> {
                throw new BadJwtException("JWT_PUBLIC_KEY is not set");
            };
        }
        return JwtValidation.decoder(publicKeys, TokenClaims.AUDIENCE_AUDIT);
    }

    @Bean
    public AuthenticationEntryPoint apiAuthenticationEntryPoint() {
        return (request, response, exception) -> writeSecurityError(request, response, HttpStatus.UNAUTHORIZED,
                "UNAUTHENTICATED", "Authentication required", "Inicia sesión para continuar.");
    }

    @Bean
    public AccessDeniedHandler apiAccessDeniedHandler() {
        return (request, response, exception) -> writeSecurityError(request, response, HttpStatus.FORBIDDEN,
                "FORBIDDEN", "Insufficient permissions", "Tu cuenta no tiene permiso para esta operación.");
    }

    @Override
    protected void configure(HttpSecurity http) throws Exception {
        http
                // No cookies: the token travels in the Authorization header, so CSRF does not apply.
                .csrf().disable()
                // Enabled by default by the adapter; it would answer /logout before the rules below.
                .logout().disable()
                .sessionManagement()
                .sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                .and()
                .authorizeRequests()
                .antMatchers("/actuator/health", "/actuator/health/**").permitAll()
                .antMatchers("/actuator/**").hasRole("ADMIN")
                .antMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                .antMatchers("/api/audit/**").hasAnyRole("AUDITOR", "ADMIN")
                .anyRequest().denyAll()
                .and()
                // Requests without a token, and valid tokens without the required role.
                .exceptionHandling()
                .authenticationEntryPoint(apiAuthenticationEntryPoint())
                .accessDeniedHandler(apiAccessDeniedHandler())
                .and()
                .oauth2ResourceServer()
                // Requests with an invalid token, rejected earlier by the bearer token filter.
                .authenticationEntryPoint(apiAuthenticationEntryPoint())
                .jwt()
                .jwtAuthenticationConverter(JwtValidation.authenticationConverter());
    }

    private void writeSecurityError(HttpServletRequest request, HttpServletResponse response, HttpStatus status,
                                    String code, String title, String detail) throws IOException {
        // Same id as the response header set by RequestIdFilter (ADR-21).
        String requestId = RequestId.from(request);
        ApiError error = new ApiError();
        error.setType("https://api.urbanpulse.com/problems/" + code.toLowerCase());
        error.setTitle(title);
        error.setStatus(status.value());
        error.setCode(code);
        error.setDetail(detail);
        error.setInstance(request.getRequestURI());
        error.setRequestId(requestId);
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader(RequestId.HEADER, requestId);
        objectMapper.writeValue(response.getOutputStream(), error);
    }
}

package com.urbanpulse.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanpulse.entity.User;
import com.urbanpulse.enums.Role;
import com.urbanpulse.repository.UserRepository;
import com.urbanpulse.security.token.JwtValidation;
import com.urbanpulse.security.token.TestTokenKeys;
import com.urbanpulse.security.token.TokenClaims;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * POST /api/auth/tokens (ADR-17): the session of AUDITOR or ADMIN is exchanged for an audit token
 * that the audit service accepts; any other case is refused with the common ApiError.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AccessTokenControllerTest {

    private static final String AUDIT_REQUEST = "{\"audience\": \"" + TokenClaims.AUDIENCE_AUDIT + "\"}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ObjectMapper objectMapper;

    private User storedUser(Role role) {
        User user = new User();
        user.setName("Usuaria " + role);
        user.setEmail(role.name().toLowerCase() + "." + UUID.randomUUID() + "@urbanpulse.test");
        user.setRole(role);
        user.setActive(true);
        return userRepository.save(user);
    }

    private MockHttpServletRequestBuilder tokenRequest(String body) {
        return post("/api/auth/tokens").contentType(MediaType.APPLICATION_JSON).content(body);
    }

    @Test
    void shouldIssueAuditTokenThatTheAuditServiceAccepts() throws Exception {
        User auditor = storedUser(Role.AUDITOR);

        MvcResult result = mockMvc.perform(tokenRequest(AUDIT_REQUEST)
                        .with(user(auditor.getEmail()).roles("AUDITOR")).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.tokenType", is("Bearer")))
                .andExpect(jsonPath("$.audience", is(TokenClaims.AUDIENCE_AUDIT)))
                .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("expiresIn").asLong()).isBetween(290L, 300L);

        // Validated exactly as audit-service will do it, with the monolith's public key only.
        Jwt jwt = JwtValidation.decoder(TestTokenKeys.publicKeyBase64(TestTokenKeys.MONOLITH),
                TokenClaims.AUDIENCE_AUDIT).decode(body.get("accessToken").asText());
        assertThat(jwt.getSubject()).isEqualTo(auditor.getId().toString());
        assertThat(jwt.getClaimAsString(TokenClaims.ROLE)).isEqualTo("AUDITOR");
        // Only identity and role: no email or name in the token (ADR-17, privacy of F5).
        assertThat(jwt.getClaims()).doesNotContainKeys("email", "name");
    }

    @Test
    void shouldIssueAuditTokenToAdmin() throws Exception {
        User admin = storedUser(Role.ADMIN);

        mockMvc.perform(tokenRequest(AUDIT_REQUEST).with(user(admin.getEmail()).roles("ADMIN")).with(csrf()))
                .andExpect(status().isOk());
    }

    @Test
    void shouldRefuseAuditTokenToRolesWithoutAuditAccess() throws Exception {
        for (Role role : new Role[]{Role.CITIZEN, Role.OPERATOR, Role.TECHNICIAN, Role.ANALYST}) {
            User user = storedUser(role);

            mockMvc.perform(tokenRequest(AUDIT_REQUEST).with(user(user.getEmail()).roles(role.name())).with(csrf()))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code", is("FORBIDDEN")))
                    .andExpect(jsonPath("$.accessToken").doesNotExist());
        }
    }

    @Test
    void shouldRefuseContextTokenToUsers() throws Exception {
        // F4 only accepts the monolith's technical identity, never a user token.
        User admin = storedUser(Role.ADMIN);

        mockMvc.perform(tokenRequest("{\"audience\": \"" + TokenClaims.AUDIENCE_CONTEXT + "\"}")
                        .with(user(admin.getEmail()).roles("ADMIN")).with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    void shouldRequireSession() throws Exception {
        mockMvc.perform(tokenRequest(AUDIT_REQUEST).with(csrf()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code", is("UNAUTHENTICATED")));
    }

    @Test
    void shouldRequireCsrfToken() throws Exception {
        User auditor = storedUser(Role.AUDITOR);

        mockMvc.perform(tokenRequest(AUDIT_REQUEST).with(user(auditor.getEmail()).roles("AUDITOR")))
                .andExpect(status().isForbidden());
    }

    @Test
    void shouldRejectUnknownAudience() throws Exception {
        User auditor = storedUser(Role.AUDITOR);

        mockMvc.perform(tokenRequest("{\"audience\": \"urbanpulse-unknown\"}")
                        .with(user(auditor.getEmail()).roles("AUDITOR")).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("BAD_REQUEST")));
    }

    @Test
    void shouldRejectMissingAudience() throws Exception {
        User auditor = storedUser(Role.AUDITOR);

        mockMvc.perform(tokenRequest("{}").with(user(auditor.getEmail()).roles("AUDITOR")).with(csrf()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("VALIDATION_ERROR")));
    }

    @Test
    void shouldUseRoleStoredInDatabaseNotTheSessionOne() throws Exception {
        // The session still says AUDITOR but an admin has demoted the account: no audit token.
        User demoted = storedUser(Role.CITIZEN);

        mockMvc.perform(tokenRequest(AUDIT_REQUEST).with(user(demoted.getEmail()).roles("AUDITOR")).with(csrf()))
                .andExpect(status().isForbidden());
    }
}

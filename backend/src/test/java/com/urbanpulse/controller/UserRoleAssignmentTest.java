package com.urbanpulse.controller;

import com.urbanpulse.entity.User;
import com.urbanpulse.enums.Role;
import com.urbanpulse.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifies how the AUDITOR role can be assigned: only an ADMIN can create AUDITOR
 * accounts, and public self-registration always creates CITIZEN accounts.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class UserRoleAssignmentTest {

    private static final String VALID_PASSWORD = "SecurePassword123!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    private String uniqueEmail(String prefix) {
        return prefix + "." + UUID.randomUUID() + "@urbanpulse.test";
    }

    private String userJson(String name, String email, String role) {
        return "{\"name\": \"" + name + "\", "
                + "\"email\": \"" + email + "\", "
                + "\"password\": \"" + VALID_PASSWORD + "\", "
                + "\"role\": \"" + role + "\"}";
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void shouldCreateAuditorAccountWhenAdminCreatesManagedUser() throws Exception {
        String email = uniqueEmail("auditor");

        mockMvc.perform(post("/api/admin/users")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(userJson("Auditora Municipal", email, "AUDITOR")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email", is(email)))
                .andExpect(jsonPath("$.role", is("AUDITOR")))
                .andExpect(jsonPath("$.id").exists());

        User stored = userRepository.findByEmailIgnoreCase(email).orElseThrow(AssertionError::new);
        assertThat(stored.getRole()).isEqualTo(Role.AUDITOR);
        assertThat(stored.getActive()).isTrue();
    }

    @Test
    @WithAnonymousUser
    void shouldCreateCitizenWhenPublicRegistrationRequestsAuditorRole() throws Exception {
        String email = uniqueEmail("citizen");

        mockMvc.perform(post("/api/users")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(userJson("Vecina Curiosa", email, "AUDITOR")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email", is(email)))
                .andExpect(jsonPath("$.role", is("CITIZEN")));

        User stored = userRepository.findByEmailIgnoreCase(email).orElseThrow(AssertionError::new);
        assertThat(stored.getRole()).isEqualTo(Role.CITIZEN);
    }

    @Test
    @WithMockUser(roles = "AUDITOR")
    void shouldReturnForbiddenWhenAuditorCreatesManagedUser() throws Exception {
        String email = uniqueEmail("forbidden");

        mockMvc.perform(post("/api/admin/users")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(userJson("Otro Auditor", email, "AUDITOR")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("FORBIDDEN")));

        assertThat(userRepository.existsByEmailIgnoreCase(email)).isFalse();
    }
}

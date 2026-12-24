package com.urbanpulse.controller;

import com.urbanpulse.entity.User;
import com.urbanpulse.enums.Role;
import com.urbanpulse.repository.UserRepository;
import com.urbanpulse.service.DemoAccountService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Demo login enabled (ADR-12): one account per role, taken from initial-data.json. */
@SpringBootTest(properties = DemoAccountService.ENABLED_PROPERTY + "=true")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class DemoLoginControllerTest {

    private static final String AUDITOR_EMAIL = "auditor@urbanpulse.es";
    private static final String PUBLIC_PASSWORD = "contrasenasegura123";
    private static final String ALL_ROLES = "[{\"role\":\"CITIZEN\"},{\"role\":\"OPERATOR\"},{\"role\":\"TECHNICIAN\"},"
            + "{\"role\":\"ADMIN\"},{\"role\":\"ANALYST\"},{\"role\":\"AUDITOR\"}]";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private DemoAccountService demoAccountService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private MockHttpServletRequestBuilder demoLogin(String body) {
        return post("/api/auth/demo-login").contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private User auditor() {
        return userRepository.findByEmailIgnoreCase(AUDITOR_EMAIL).orElseThrow();
    }

    private void deleteAuditor() {
        userRepository.delete(auditor());
        userRepository.flush();
    }

    @Test
    void shouldListOnlyTheRoles() throws Exception {
        // Strict comparison: any extra field, such as an email, would make it fail.
        mockMvc.perform(get("/api/auth/demo-accounts"))
                .andExpect(status().isOk())
                .andExpect(content().json(ALL_ROLES, true));
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void shouldOpenSessionWithEachRole(Role role) throws Exception {
        MockHttpSession session = new MockHttpSession();
        String initialSessionId = session.getId();

        mockMvc.perform(demoLogin("{\"role\": \"" + role + "\"}").session(session).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role", is(role.name())))
                .andExpect(jsonPath("$.password").doesNotExist());

        assertThat(session.getId()).as("session id, against session fixation").isNotEqualTo(initialSessionId);
        mockMvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role", is(role.name())));

        SecurityContext context = (SecurityContext) session.getAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertThat(context.getAuthentication().getAuthorities()).extracting("authority")
                .containsExactly("ROLE_" + role);
        assertThat(((UserDetails) context.getAuthentication().getPrincipal()).getPassword()).isNull();
    }

    @Test
    void shouldRejectInvalidRole() throws Exception {
        mockMvc.perform(demoLogin("{\"role\": \"UNKNOWN\"}").with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("BAD_REQUEST")));
    }

    @Test
    void shouldRejectMissingRole() throws Exception {
        mockMvc.perform(demoLogin("{}").with(csrf()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("VALIDATION_ERROR")));
    }

    @Test
    void shouldRequireCsrfToken() throws Exception {
        mockMvc.perform(demoLogin("{\"role\": \"ADMIN\"}")).andExpect(status().isForbidden());
    }

    @Test
    void shouldNotOfferAccountWithAnotherRole() throws Exception {
        User auditor = auditor();
        auditor.setRole(Role.CITIZEN);
        userRepository.saveAndFlush(auditor);

        assertAuditorIsNotAvailable();
    }

    @Test
    void shouldNotOfferInactiveAccount() throws Exception {
        User auditor = auditor();
        auditor.setActive(false);
        userRepository.saveAndFlush(auditor);

        assertAuditorIsNotAvailable();
    }

    private void assertAuditorIsNotAvailable() throws Exception {
        assertThat(demoAccountService.findAvailableRoles())
                .containsExactlyElementsOf(Arrays.asList(Role.CITIZEN, Role.OPERATOR, Role.TECHNICIAN,
                        Role.ADMIN, Role.ANALYST));
        mockMvc.perform(demoLogin("{\"role\": \"AUDITOR\"}").with(csrf()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code", is("NOT_FOUND")));
    }

    @Test
    void shouldCreateMissingAccountInDatabaseWithUsers() {
        // A database created before AUDITOR was added to initial-data.json.
        deleteAuditor();
        long before = userRepository.count();
        assertThat(before).isPositive();

        demoAccountService.createMissingAccounts();

        assertThat(userRepository.count()).isEqualTo(before + 1);
        assertThat(auditor().getRole()).isEqualTo(Role.AUDITOR);
        assertThat(demoAccountService.findAvailableRoles()).containsExactly(Role.values());
    }

    @Test
    void shouldNotUsePublicPasswordInCreatedAccounts() {
        deleteAuditor();

        demoAccountService.createMissingAccounts();

        assertThat(passwordEncoder.matches(PUBLIC_PASSWORD, auditor().getPassword())).isFalse();
    }

    @Test
    void shouldNotDuplicateOrChangeExistingAccounts() {
        long before = userRepository.count();
        String password = auditor().getPassword();

        demoAccountService.createMissingAccounts();
        demoAccountService.createMissingAccounts();

        assertThat(userRepository.count()).isEqualTo(before);
        assertThat(auditor().getPassword()).isEqualTo(password);
    }
}

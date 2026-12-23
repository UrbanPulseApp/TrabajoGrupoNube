package com.urbanpulse.controller;

import com.urbanpulse.entity.User;
import com.urbanpulse.enums.Role;
import com.urbanpulse.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Read-only list of the technicians that can receive an assignment (RF11): only active ones, only
 * their id and name, and only for the roles that create assignments.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class TechnicianControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    private User saveUser(String name, Role role, boolean active) {
        User user = new User();
        user.setName(name);
        user.setEmail("technicians." + UUID.randomUUID() + "@urbanpulse.test");
        user.setRole(role);
        user.setActive(active);
        return userRepository.save(user);
    }

    @Test
    @WithMockUser(roles = "OPERATOR")
    void shouldListOnlyActiveTechnicians() throws Exception {
        User active = saveUser("Técnica Activa", Role.TECHNICIAN, true);
        User inactive = saveUser("Técnico Inactivo", Role.TECHNICIAN, false);
        User operator = saveUser("Operador Activo", Role.OPERATOR, true);

        mockMvc.perform(get("/api/technicians?size=100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", hasItem(active.getId().toString())))
                .andExpect(jsonPath("$.content[*].id", not(hasItem(inactive.getId().toString()))))
                .andExpect(jsonPath("$.content[*].id", not(hasItem(operator.getId().toString()))));
    }

    @Test
    @WithMockUser(roles = "OPERATOR")
    void shouldExposeOnlyIdAndName() throws Exception {
        User technician = saveUser("Técnica Activa", Role.TECHNICIAN, true);

        mockMvc.perform(get("/api/technicians?size=100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.id == '" + technician.getId() + "')].name",
                        contains("Técnica Activa")))
                .andExpect(jsonPath("$.content[0].length()", is(2)));
    }

    @Test
    @WithMockUser(roles = "OPERATOR")
    void shouldPageTechniciansByName() throws Exception {
        userRepository.findAll().stream()
                .filter(stored -> stored.getRole() == Role.TECHNICIAN)
                .forEach(stored -> stored.setActive(false));
        saveUser("Carmen", Role.TECHNICIAN, true);
        saveUser("Ana", Role.TECHNICIAN, true);
        saveUser("Bruno", Role.TECHNICIAN, true);

        mockMvc.perform(get("/api/technicians?size=2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(3)))
                .andExpect(jsonPath("$.content[*].name", contains("Ana", "Bruno")));
    }

    @Test
    @WithMockUser(roles = "OPERATOR")
    void shouldRejectPageLargerThanTheMaximum() throws Exception {
        mockMvc.perform(get("/api/technicians?size=101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("BAD_REQUEST")));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void shouldAllowAdminToListTechnicians() throws Exception {
        mockMvc.perform(get("/api/technicians")).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"CITIZEN", "TECHNICIAN", "ANALYST", "AUDITOR"})
    void shouldForbidRolesThatCannotAssign(String role) throws Exception {
        mockMvc.perform(get("/api/technicians").with(user("someone@urbanpulse.test").roles(role)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("FORBIDDEN")));
        // Spring MVC also serves the path with a trailing slash: it must not skip the rule.
        mockMvc.perform(get("/api/technicians/").with(user("someone@urbanpulse.test").roles(role)))
                .andExpect(status().isForbidden());
    }

    @Test
    void shouldRequireSession() throws Exception {
        mockMvc.perform(get("/api/technicians")).andExpect(status().isUnauthorized());
    }
}

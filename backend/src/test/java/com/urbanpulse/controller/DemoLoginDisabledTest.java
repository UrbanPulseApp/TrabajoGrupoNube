package com.urbanpulse.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Without configuration the demo login does not exist (ADR-12). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DemoLoginDisabledTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void shouldNotListDemoAccounts() throws Exception {
        mockMvc.perform(get("/api/auth/demo-accounts")).andExpect(status().isNotFound());
    }

    @Test
    void shouldNotLogIn() throws Exception {
        for (String body : new String[]{"{\"role\": \"ADMIN\"}", "{\"role\": \"UNKNOWN\"}"}) {
            mockMvc.perform(post("/api/auth/demo-login").with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isNotFound());
        }
    }

    @Test
    void shouldRequireCsrfTokenLikeAnyOtherWrite() throws Exception {
        mockMvc.perform(post("/api/auth/demo-login")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\": \"ADMIN\"}"))
                .andExpect(status().isForbidden());
    }
}

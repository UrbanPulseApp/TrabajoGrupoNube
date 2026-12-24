package com.urbanpulse.controller;

import com.urbanpulse.entity.Incident;
import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.repository.IncidentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The role rules in SecurityConfiguration are written for exact paths. A URL with a trailing slash
 * does not match them, so it must not reach a controller either.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class TrailingSlashAuthorizationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private IncidentRepository incidentRepository;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlerMapping;

    private Incident createReportedIncident() {
        Incident incident = new Incident();
        incident.setTitle("Semáforo averiado");
        incident.setDescription("El semáforo permanece en rojo");
        incident.setCategory("TRAFFIC_LIGHT");
        incident.setLatitude(36.7213);
        incident.setLongitude(-4.4214);
        incident.setStatus(IncidentStatus.REPORTED);
        incident.setCreatedAt(LocalDateTime.now());
        return incidentRepository.save(incident);
    }

    @Test
    @WithMockUser(roles = "CITIZEN")
    void shouldNotLetCitizenChangeStatusThroughTrailingSlash() throws Exception {
        Incident incident = createReportedIncident();

        mockMvc.perform(patch("/api/incidents/" + incident.getId() + "/")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"REJECTED\", \"reason\": \"Citizen should not change status\"}"))
                .andExpect(status().isNotFound());

        assertEquals(IncidentStatus.REPORTED, incident.getStatus());
    }

    @ParameterizedTest
    @CsvSource({
            "CITIZEN, PATCH, /api/incidents/{id}",
            "CITIZEN, GET, /api/incidents/{id}/assignments",
            "CITIZEN, POST, /api/incidents/{id}/assignments",
            "CITIZEN, PATCH, /api/incidents/{id}/assignments/{id}",
            "AUDITOR, POST, /api/incidents",
            "AUDITOR, POST, /api/incidents/{id}/attachments",
            "AUDITOR, POST, /api/notifications",
            "AUDITOR, PATCH, /api/notifications/{id}/read"
    })
    void shouldNotReachRestrictedControllerWithTrailingSlash(String role, HttpMethod method, String path)
            throws Exception {
        String url = path.replace("{id}", UUID.randomUUID().toString());

        mockMvc.perform(request(method, url).with(csrf()).with(user("someone").roles(role)))
                .andExpect(status().isForbidden());
        assertFalse(reachesController(method, url + "/", role), method + " " + path + "/ reached its controller");
    }

    /** Covers every current and future endpoint, so a new role rule cannot reopen the gap. */
    @Test
    void shouldNotMapAnyApiEndpointWithTrailingSlash() throws Exception {
        List<String> reached = new ArrayList<>();
        int checked = 0;

        for (RequestMappingInfo mapping : handlerMapping.getHandlerMethods().keySet()) {
            for (String pattern : mapping.getPatternValues()) {
                if (!pattern.startsWith("/api/")) {
                    continue;
                }
                String url = pattern.replaceAll("\\{[^}]+}", UUID.randomUUID().toString()) + "/";
                for (RequestMethod method : mapping.getMethodsCondition().getMethods()) {
                    checked++;
                    if (reachesController(HttpMethod.valueOf(method.name()), url, "ADMIN")) {
                        reached.add(method + " " + pattern + "/");
                    }
                }
            }
        }

        assertFalse(checked == 0, "No API endpoint was checked");
        assertEquals(List.of(), reached);
    }

    private boolean reachesController(HttpMethod method, String url, String role) throws Exception {
        // Attachments are only mapped for multipart requests, so any other type would hide the match.
        MediaType contentType = url.contains("/attachments")
                ? MediaType.MULTIPART_FORM_DATA : MediaType.APPLICATION_JSON;
        Object handler = mockMvc.perform(request(method, url)
                        .contentType(contentType)
                        .with(csrf())
                        .with(user("someone").roles(role)))
                .andReturn()
                .getHandler();
        return handler instanceof HandlerMethod;
    }
}

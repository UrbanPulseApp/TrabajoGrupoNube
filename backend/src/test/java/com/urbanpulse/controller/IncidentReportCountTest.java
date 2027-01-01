package com.urbanpulse.controller;

import com.jayway.jsonpath.JsonPath;
import com.urbanpulse.entity.Incident;
import com.urbanpulse.entity.Report;
import com.urbanpulse.entity.User;
import com.urbanpulse.enums.ReportLinkType;
import com.urbanpulse.enums.Role;
import com.urbanpulse.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import javax.persistence.EntityManager;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Every incident has at least one report, and the public API only shows how many (ADR-25).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class IncidentReportCountTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void shouldStoreTheReportOfTheAuthenticatedCitizenWithTheNewIncident() throws Exception {
        User citizen = createCitizen();

        UUID incidentId = createIncident(citizen, "STREET");

        List<Report> reports = reload(incidentId).getReports();
        assertThat(reports).hasSize(1);
        Report report = reports.get(0);
        assertThat(report.getReporterId()).isEqualTo(citizen.getId());
        assertThat(report.getDescription()).isEqualTo("Bache hondo en el carril bus");
        assertThat(report.getCategory()).isEqualTo("STREET");
        assertThat(report.getLatitude()).isEqualTo(36.7185);
        assertThat(report.getLongitude()).isEqualTo(-4.4205);
        assertThat(report.getLinkType()).isEqualTo(ReportLinkType.ORIGINAL);
    }

    @Test
    void shouldReturnTheReportCountInTheDetailTheListTheDuplicatesAndTheMap() throws Exception {
        String category = "REPORTS-" + UUID.randomUUID();
        String id = createIncident(createCitizen(), category).toString();

        mockMvc.perform(get("/api/incidents/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reportCount", is(1)));
        mockMvc.perform(get("/api/incidents").param("category", category))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].reportCount", is(1)));
        mockMvc.perform(get("/api/incidents/duplicates")
                        .param("latitude", "36.7185").param("longitude", "-4.4205").param("category", category))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].reportCount", is(1)));
        mockMvc.perform(get("/api/incidents/map")
                        .param("minLatitude", "36").param("maxLatitude", "37")
                        .param("minLongitude", "-5").param("maxLongitude", "-4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.id == '" + id + "')].reportCount", contains(1)));
    }

    @Test
    void shouldNotExposeWhoReportedInThePublicDetail() throws Exception {
        UUID incidentId = createIncident(createCitizen(), "STREET");

        mockMvc.perform(get("/api/incidents/" + incidentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reports").doesNotExist())
                .andExpect(jsonPath("$.reporterId").doesNotExist());
    }

    @Test
    void shouldLoadTheSampleIncidentsWithTheirReport() {
        // The sample data is loaded when the context starts, before any test.
        Integer incidents = jdbcTemplate.queryForObject("SELECT count(*) FROM incidents", Integer.class);
        Integer withOneReport = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM incidents i WHERE i.report_count = 1 "
                        + "AND (SELECT count(*) FROM reports r WHERE r.incident_id = i.id) = 1", Integer.class);

        assertThat(incidents).isPositive();
        assertThat(withOneReport).isEqualTo(incidents);
    }

    private UUID createIncident(User citizen, String category) throws Exception {
        String json = "{\"title\": \"Bache peligroso Alameda\", "
                + "\"description\": \"Bache hondo en el carril bus\", "
                + "\"category\": \"" + category + "\", "
                + "\"latitude\": 36.7185, \"longitude\": -4.4205}";
        String body = mockMvc.perform(post("/api/incidents")
                        .with(user(citizen.getEmail()).roles("CITIZEN"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reportCount", is(1)))
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(body, "$.id"));
    }

    // Reads the incident from the database instead of the persistence context shared with the request.
    private Incident reload(UUID incidentId) {
        entityManager.flush();
        entityManager.clear();
        return entityManager.find(Incident.class, incidentId);
    }

    private User createCitizen() {
        User citizen = new User();
        citizen.setName("Vecina que avisa");
        citizen.setEmail("reporter." + UUID.randomUUID() + "@urbanpulse.test");
        citizen.setRole(Role.CITIZEN);
        citizen.setActive(true);
        return userRepository.save(citizen);
    }
}

package com.urbanpulse.service;

import com.urbanpulse.dto.CreateReportRequest;
import com.urbanpulse.dto.UpdateIncidentStatusRequest;
import com.urbanpulse.entity.Incident;
import com.urbanpulse.entity.User;
import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.enums.Role;
import com.urbanpulse.repository.IncidentRepository;
import com.urbanpulse.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * No report is lost when several people report the same incident at once, or when an operator
 * changes its status meanwhile. The test is not transactional because it needs real commits, so it
 * deletes what it creates.
 */
@SpringBootTest
@ActiveProfiles("test")
class ReportConcurrencyTest {

    private static final int NEIGHBOURS = 6;

    @Autowired
    private ReportService reportService;

    @Autowired
    private IncidentRepository incidentRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private IncidentService incidentService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<User> neighbours = new ArrayList<>();
    private UUID incidentId;

    @BeforeEach
    void createIncidentAndNeighbours() {
        Incident incident = new Incident();
        incident.setTitle("Bache concurrente");
        incident.setDescription("Descripción original");
        incident.setCategory("STREET");
        incident.setLatitude(36.7185);
        incident.setLongitude(-4.4205);
        incident.setStatus(IncidentStatus.REPORTED);
        incident.addOriginalReport(null);
        incidentId = incidentRepository.save(incident).getId();
        for (int index = 0; index < NEIGHBOURS; index++) {
            User user = new User();
            user.setName("Vecina " + index);
            user.setEmail("concurrent." + UUID.randomUUID() + "@urbanpulse.test");
            user.setRole(Role.CITIZEN);
            neighbours.add(userRepository.save(user));
        }
    }

    @AfterEach
    void deleteCreatedRows() {
        jdbcTemplate.update("DELETE FROM reports WHERE incident_id = ?", incidentId);
        jdbcTemplate.update("DELETE FROM status_changes WHERE incident_id = ?", incidentId);
        jdbcTemplate.update("DELETE FROM incidents WHERE id = ?", incidentId);
        userRepository.deleteAll(neighbours);
    }

    @Test
    void shouldCountEveryPersonWhenTheyReportAtTheSameTime() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(NEIGHBOURS);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<?>> results = new ArrayList<>();
            for (User neighbour : neighbours) {
                results.add(executor.submit(() -> {
                    start.await();
                    joinAs(neighbour);
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> result : results) {
                result.get(30, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(storedReportCount()).isEqualTo(1 + NEIGHBOURS);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM reports WHERE incident_id = ?", Integer.class, incidentId))
                .isEqualTo(1 + NEIGHBOURS);
    }

    @Test
    void shouldKeepTheNewReportsWhenAnOperatorChangesTheStatusMeanwhile() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(NEIGHBOURS + 1);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<?>> results = new ArrayList<>();
            for (User neighbour : neighbours) {
                results.add(executor.submit(() -> {
                    start.await();
                    joinAs(neighbour);
                    return null;
                }));
            }
            results.add(executor.submit(() -> {
                start.await();
                UpdateIncidentStatusRequest request = new UpdateIncidentStatusRequest();
                request.setStatus(IncidentStatus.VALIDATED);
                incidentService.transition(incidentId, request);
                return null;
            }));
            start.countDown();
            for (Future<?> result : results) {
                result.get(30, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(storedReportCount()).isEqualTo(1 + NEIGHBOURS);
        assertThat(incidentRepository.findById(incidentId)).get()
                .extracting(Incident::getStatus).isEqualTo(IncidentStatus.VALIDATED);
    }

    private void joinAs(User user) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                user.getEmail(), null, AuthorityUtils.createAuthorityList("ROLE_CITIZEN")));
        try {
            CreateReportRequest request = new CreateReportRequest();
            request.setDescription("Yo también lo he visto");
            request.setCategory("STREET");
            request.setLatitude(36.7185);
            request.setLongitude(-4.4205);
            request.setTargetIncidentId(incidentId);
            reportService.create(request);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private int storedReportCount() {
        return jdbcTemplate.queryForObject(
                "SELECT report_count FROM incidents WHERE id = ?", Integer.class, incidentId);
    }
}

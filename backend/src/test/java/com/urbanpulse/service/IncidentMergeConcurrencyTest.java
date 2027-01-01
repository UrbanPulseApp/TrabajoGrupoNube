package com.urbanpulse.service;

import com.urbanpulse.dto.CreateReportRequest;
import com.urbanpulse.dto.MergeIncidentsRequest;
import com.urbanpulse.dto.SplitIncidentRequest;
import com.urbanpulse.entity.Incident;
import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.enums.ReportLinkType;
import com.urbanpulse.repository.IncidentRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.persistence.OptimisticLockException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Of two simultaneous operations on the same incident only the first one is applied, and no report is
 * lost (ADR-27). Not transactional because it needs real commits, so it deletes what it creates.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class IncidentMergeConcurrencyTest {

    private static final int NEIGHBOURS = 6;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private IncidentGroupingService groupingService;

    @Autowired
    private ReportService reportService;

    @Autowired
    private IncidentRepository incidentRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<UUID> incidentIds = new ArrayList<>();
    private UUID principalId;
    private UUID otherPrincipalId;
    private UUID duplicateId;

    @BeforeEach
    void createIncidents() {
        principalId = createIncident();
        otherPrincipalId = createIncident();
        duplicateId = createIncident();
    }

    @AfterEach
    void deleteCreatedRows() {
        for (UUID id : incidentIds) {
            jdbcTemplate.update("DELETE FROM reports WHERE incident_id = ?", id);
            jdbcTemplate.update("DELETE FROM grouping_dismissals WHERE incident_id = ?", id);
            jdbcTemplate.update("DELETE FROM status_changes WHERE incident_id = ?", id);
            jdbcTemplate.update("UPDATE incidents SET merged_into_incident_id = NULL WHERE id = ?", id);
        }
        incidentIds.forEach(id -> jdbcTemplate.update("DELETE FROM incidents WHERE id = ?", id));
    }

    @Test
    void shouldAnswerConflictToTheSecondOperatorWhoMergesTheSameDuplicate() {
        inATransactionThatAlreadyRead(duplicateId, () -> mergeInAnotherThread(principalId, duplicateId), () ->
                mockMvc.perform(post("/api/incidents/" + otherPrincipalId + "/merge")
                                .with(user("operator@urbanpulse.test").roles("OPERATOR")).with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"sourceIncidentIds\": [\"" + duplicateId + "\"], \"reason\": \"Duplicada\"}"))
                        .andExpect(status().isConflict())
                        .andExpect(jsonPath("$.code", is("CONCURRENT_MODIFICATION")))
                        .andExpect(jsonPath("$.requestId").exists())
                        .andExpect(header().exists("X-Request-ID")));

        assertThat(countReports(principalId)).isEqualTo(2);
        assertThat(countReports(otherPrincipalId)).isEqualTo(1);
        assertThat(countReports(duplicateId)).isZero();
        assertThat(incidentRepository.findById(duplicateId)).get()
                .extracting(Incident::getMergedIntoIncidentId).isEqualTo(principalId);
    }

    @Test
    void shouldAnswerConflictWhenTwoSplitsWouldLeaveTheIncidentWithoutReports() {
        // Both reports belong to the same person, so splitting one does not change the counter.
        UUID reporterId = UUID.randomUUID();
        List<UUID> reportIds = createReportsOfTheSamePerson(duplicateId, reporterId);

        inATransactionThatAlreadyRead(duplicateId, () -> splitInAnotherThread(duplicateId, reportIds.get(0)), () ->
                mockMvc.perform(post("/api/incidents/" + duplicateId + "/split")
                                .with(user("operator@urbanpulse.test").roles("OPERATOR")).with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"reportIds\": [\"" + reportIds.get(1) + "\"], \"targetIncidentId\": \""
                                        + otherPrincipalId + "\", \"reason\": \"Error\"}"))
                        .andExpect(status().isConflict())
                        .andExpect(jsonPath("$.code", is("CONCURRENT_MODIFICATION"))));

        assertThat(countReports(duplicateId)).isEqualTo(1);
    }

    @Test
    void shouldNotLoseTheReportsThatArriveDuringAMerge() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(NEIGHBOURS + 1);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<?>> results = new ArrayList<>();
            for (int index = 0; index < NEIGHBOURS; index++) {
                results.add(executor.submit(() -> {
                    start.await();
                    reportOnDuplicate();
                    return null;
                }));
            }
            results.add(executor.submit(() -> {
                start.await();
                mergeRetryingConflicts(principalId, duplicateId);
                return null;
            }));
            start.countDown();
            for (Future<?> result : results) {
                result.get(30, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(countReports(duplicateId)).isZero();
        assertThat(countReports(principalId)).isEqualTo(2 + NEIGHBOURS);
        assertThat(incidentRepository.findById(principalId)).get()
                .extracting(Incident::getReportCount).isEqualTo(2 + NEIGHBOURS);
    }

    private interface Request {
        void perform() throws Exception;
    }

    // The operator has already read the incident when somebody else changes it.
    private void inATransactionThatAlreadyRead(UUID incidentId, Runnable otherChange, Request request) {
        new TransactionTemplate(transactionManager).execute(transactionStatus -> {
            incidentRepository.findById(incidentId).orElseThrow(AssertionError::new);
            otherChange.run();
            try {
                request.perform();
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
            transactionStatus.setRollbackOnly();
            return null;
        });
    }

    private void mergeInAnotherThread(UUID targetId, UUID sourceId) {
        runInAnotherThread(() -> merge(targetId, sourceId));
    }

    private void splitInAnotherThread(UUID sourceId, UUID reportId) {
        runInAnotherThread(() -> new TransactionTemplate(transactionManager).execute(transactionStatus -> {
            SplitIncidentRequest request = new SplitIncidentRequest();
            request.setReportIds(Collections.singletonList(reportId));
            request.setTargetIncidentId(principalId);
            request.setReason("Es otro problema");
            return groupingService.split(sourceId, request);
        }));
    }

    private void runInAnotherThread(Runnable action) {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            executor.submit(action).get(30, TimeUnit.SECONDS);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        } finally {
            executor.shutdownNow();
        }
    }

    private void merge(UUID targetId, UUID sourceId) {
        MergeIncidentsRequest request = new MergeIncidentsRequest();
        request.setSourceIncidentIds(Collections.singletonList(sourceId));
        request.setReason("Duplicada");
        groupingService.merge(targetId, request);
    }

    // The operator repeats the action after each 409; every neighbour can cause one at most.
    private void mergeRetryingConflicts(UUID targetId, UUID sourceId) {
        for (int attempt = 0; attempt <= NEIGHBOURS; attempt++) {
            try {
                merge(targetId, sourceId);
                return;
            } catch (ConcurrencyFailureException | OptimisticLockException conflict) {
                // Try again with the current data.
            }
        }
        throw new AssertionError("The merge kept failing");
    }

    private void reportOnDuplicate() {
        CreateReportRequest request = new CreateReportRequest();
        request.setDescription("Yo también lo he visto");
        request.setCategory("STREET");
        request.setLatitude(36.7185);
        request.setLongitude(-4.4205);
        request.setTargetIncidentId(duplicateId);
        reportService.create(request);
    }

    private List<UUID> createReportsOfTheSamePerson(UUID incidentId, UUID reporterId) {
        jdbcTemplate.update("DELETE FROM reports WHERE incident_id = ?", incidentId);
        List<UUID> ids = new ArrayList<>();
        for (int index = 0; index < 2; index++) {
            UUID id = UUID.randomUUID();
            jdbcTemplate.update("INSERT INTO reports (id, incident_id, reporter_id, description, category, latitude, "
                            + "longitude, link_type, created_at) VALUES (?, ?, ?, 'Aviso', 'STREET', 36.7185, -4.4205, ?, now())",
                    id, incidentId, reporterId, ReportLinkType.CITIZEN_CONFIRMED.name());
            ids.add(id);
        }
        return ids;
    }

    private int countReports(UUID incidentId) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM reports WHERE incident_id = ?", Integer.class, incidentId);
    }

    private UUID createIncident() {
        Incident incident = new Incident();
        incident.setTitle("Bache concurrente");
        incident.setDescription("Descripción original");
        incident.setCategory("STREET");
        incident.setLatitude(36.7185);
        incident.setLongitude(-4.4205);
        incident.setStatus(IncidentStatus.REPORTED);
        incident.addOriginalReport(null);
        UUID id = incidentRepository.save(incident).getId();
        incidentIds.add(id);
        return id;
    }
}

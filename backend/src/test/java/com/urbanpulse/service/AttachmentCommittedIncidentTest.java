package com.urbanpulse.service;

import com.urbanpulse.entity.Attachment;
import com.urbanpulse.entity.Incident;
import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.exception.IncidentStateConflictException;
import com.urbanpulse.repository.AttachmentRepository;
import com.urbanpulse.repository.IncidentRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Files of an incident saved in a previous transaction, as in production: the version of the incident
 * must not get in the way. Not transactional, so it deletes what it creates.
 */
@SpringBootTest
@ActiveProfiles("test")
class AttachmentCommittedIncidentTest {

    private static final byte[] PDF = "%PDF-1.4 test".getBytes(StandardCharsets.US_ASCII);

    @TempDir
    static Path attachmentsDirectory;

    @DynamicPropertySource
    static void storeFilesInATemporaryDirectory(DynamicPropertyRegistry registry) {
        registry.add("urbanpulse.attachments.directory", () -> attachmentsDirectory.toString());
    }

    @Autowired
    private AttachmentPersistenceService persistenceService;

    @Autowired
    private AttachmentRepository attachmentRepository;

    @Autowired
    private IncidentRepository incidentRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private UUID incidentId;

    @BeforeEach
    void createIncident() {
        Incident incident = new Incident();
        incident.setTitle("Bache con informe");
        incident.setDescription("Descripción original");
        incident.setCategory("STREET");
        incident.setLatitude(36.7185);
        incident.setLongitude(-4.4205);
        incident.setStatus(IncidentStatus.REPORTED);
        incident.addOriginalReport(null);
        incidentId = incidentRepository.save(incident).getId();
    }

    @AfterEach
    void deleteCreatedRows() {
        jdbcTemplate.update("DELETE FROM attachments WHERE incident_id = ?", incidentId);
        jdbcTemplate.update("DELETE FROM reports WHERE incident_id = ?", incidentId);
        jdbcTemplate.update("DELETE FROM incidents WHERE id = ?", incidentId);
    }

    @Test
    void shouldSaveAFileOfAnIncidentThatNobodyHasChanged() {
        persistenceService.savePdf(incidentId, null, "informe.pdf", PDF);

        assertThat(attachmentRepository.findByIncidentIdOrderByCreatedAtAsc(incidentId))
                .extracting(Attachment::getFilename).containsExactly("informe.pdf");
    }

    @Test
    void shouldNotSaveTheFileInAnIncidentMergedDuringTheUpload() {
        jdbcTemplate.update("UPDATE incidents SET status = 'MERGED' WHERE id = ?", incidentId);

        assertThatThrownBy(() -> persistenceService.savePdf(incidentId, null, "informe.pdf", PDF))
                .isInstanceOf(IncidentStateConflictException.class);
        assertThat(attachmentRepository.countByIncidentId(incidentId)).isZero();
    }
}

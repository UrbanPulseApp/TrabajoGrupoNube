package com.urbanpulse.controller;

import com.urbanpulse.entity.Incident;
import com.urbanpulse.entity.User;
import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.enums.Role;
import com.urbanpulse.repository.AttachmentRepository;
import com.urbanpulse.repository.IncidentRepository;
import com.urbanpulse.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Each attachment remembers the report it came with, so it can move with it (ADR-25).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AttachmentReportLinkTest {

    @TempDir
    static Path attachmentsDirectory;

    @DynamicPropertySource
    static void storeFilesInATemporaryDirectory(DynamicPropertyRegistry registry) {
        registry.add("urbanpulse.attachments.directory", () -> attachmentsDirectory.toString());
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private IncidentRepository incidentRepository;

    @Autowired
    private AttachmentRepository attachmentRepository;

    @Test
    void shouldLinkTheAttachmentToTheReportOfItsAuthor() throws Exception {
        User citizen = createCitizen();
        Incident incident = createIncident(citizen);
        UUID reportId = incident.getReports().get(0).getId();

        upload(incident, reportId, citizen).andExpect(status().isCreated());

        assertThat(attachmentRepository.findByIncidentIdOrderByCreatedAtAsc(incident.getId()))
                .singleElement()
                .satisfies(attachment -> assertThat(attachment.getReportId()).isEqualTo(reportId));
    }

    @Test
    void shouldStillAcceptAttachmentsWithoutReport() throws Exception {
        User citizen = createCitizen();
        Incident incident = createIncident(citizen);

        upload(incident, null, citizen).andExpect(status().isCreated());

        assertThat(attachmentRepository.findByIncidentIdOrderByCreatedAtAsc(incident.getId()))
                .singleElement()
                .satisfies(attachment -> assertThat(attachment.getReportId()).isNull());
    }

    @Test
    void shouldRejectTheReportOfAnotherIncident() throws Exception {
        User citizen = createCitizen();
        Incident incident = createIncident(citizen);
        Incident another = createIncident(citizen);

        upload(incident, another.getReports().get(0).getId(), citizen).andExpect(status().isNotFound());

        assertThat(attachmentRepository.countByIncidentId(incident.getId())).isZero();
    }

    @Test
    void shouldForbidAttachingFilesToTheReportOfAnotherPerson() throws Exception {
        Incident incident = createIncident(createCitizen());

        upload(incident, incident.getReports().get(0).getId(), createCitizen())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("FORBIDDEN")));

        assertThat(attachmentRepository.countByIncidentId(incident.getId())).isZero();
    }

    @Test
    void shouldAddTheAttachmentToThePrincipalWhenTheIncidentWasMergedMeanwhile() throws Exception {
        User citizen = createCitizen();
        Incident duplicate = createIncident(citizen);
        Incident principal = createIncident(createCitizen());
        UUID reportId = duplicate.getReports().get(0).getId();
        principal.absorb(duplicate);
        duplicate.setStatus(IncidentStatus.MERGED);
        incidentRepository.flush();

        upload(duplicate, reportId, citizen)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.incidentId", is(principal.getId().toString())));

        assertThat(attachmentRepository.countByIncidentId(duplicate.getId())).isZero();
        assertThat(attachmentRepository.countByIncidentId(principal.getId())).isEqualTo(1);
    }

    private ResultActions upload(Incident incident, UUID reportId, User author) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "informe.pdf", "application/pdf",
                "%PDF-1.4 test".getBytes(StandardCharsets.US_ASCII));
        MockHttpServletRequestBuilder request = multipart("/api/incidents/" + incident.getId() + "/attachments").file(file);
        if (reportId != null) {
            request.param("reportId", reportId.toString());
        }
        return mockMvc.perform(request.with(user(author.getEmail()).roles("CITIZEN")).with(csrf()));
    }

    private Incident createIncident(User reporter) {
        Incident incident = new Incident();
        incident.setTitle("Bache con informe");
        incident.setDescription("Descripción original");
        incident.setCategory("STREET");
        incident.setLatitude(36.7185);
        incident.setLongitude(-4.4205);
        incident.setStatus(IncidentStatus.REPORTED);
        incident.addOriginalReport(reporter.getId());
        return incidentRepository.saveAndFlush(incident);
    }

    private User createCitizen() {
        User user = new User();
        user.setName("Vecina con foto");
        user.setEmail("attachment." + UUID.randomUUID() + "@urbanpulse.test");
        user.setRole(Role.CITIZEN);
        user.setActive(true);
        return userRepository.save(user);
    }
}

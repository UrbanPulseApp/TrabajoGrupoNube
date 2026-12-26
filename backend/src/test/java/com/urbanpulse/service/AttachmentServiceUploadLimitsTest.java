package com.urbanpulse.service;

import com.urbanpulse.exception.ImageStorageUnavailableException;
import com.urbanpulse.repository.AttachmentRepository;
import com.urbanpulse.repository.IncidentRepository;
import com.urbanpulse.repository.ReportRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockMultipartFile;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AttachmentServiceUploadLimitsTest {
    private AttachmentRepository attachmentRepository;
    private IncidentRepository incidentRepository;
    private ObjectProvider<ImageStorage> imageStorageProvider;
    private AttachmentUploadReservationService reservationService;
    private AttachmentPersistenceService persistenceService;
    private ImageStorage imageStorage;
    private AttachmentService attachmentService;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        attachmentRepository = mock(AttachmentRepository.class);
        incidentRepository = mock(IncidentRepository.class);
        imageStorageProvider = mock(ObjectProvider.class);
        reservationService = mock(AttachmentUploadReservationService.class);
        persistenceService = mock(AttachmentPersistenceService.class);
        imageStorage = mock(ImageStorage.class);
        when(imageStorageProvider.getIfAvailable()).thenReturn(imageStorage);
        attachmentService = new AttachmentService(attachmentRepository, incidentRepository,
                mock(ReportRepository.class), mock(CurrentUserProvider.class), imageStorageProvider, reservationService, persistenceService, "uploads/attachments");
    }

    @Test
    void rejectsImageLargerThanTenMegabytesBeforeCloudinaryUpload() {
        byte[] content = new byte[10 * 1024 * 1024 + 1];
        MockMultipartFile file = new MockMultipartFile("file", "large.jpg", "image/jpeg", content);

        assertThrows(IllegalArgumentException.class,
                () -> attachmentService.upload(UUID.randomUUID(), null, file));

        verify(reservationService, never()).reserve(any(), any());
        verify(imageStorage, never()).upload(any(), any(), any());
    }

    @Test
    void rejectsUnsupportedFormatBeforeCloudinaryUpload() {
        MockMultipartFile file = new MockMultipartFile("file", "animated.gif", "image/gif",
                new byte[] {'G', 'I', 'F', '8', '9', 'a'});

        assertThrows(IllegalArgumentException.class,
                () -> attachmentService.upload(UUID.randomUUID(), null, file));

        verify(reservationService, never()).reserve(any(), any());
        verify(imageStorage, never()).upload(any(), any(), any());
    }

    @Test
    void rejectsImageWhenAllFourAttachmentSlotsAreOccupied() {
        UUID incidentId = UUID.randomUUID();
        MockMultipartFile file = new MockMultipartFile("file", "valid.jpg", "image/jpeg",
                new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF});
        org.mockito.Mockito.doThrow(new IllegalArgumentException("Una incidencia admite como máximo 4 evidencias"))
                .when(reservationService).reserve(any(), any());

        assertThrows(IllegalArgumentException.class,
                () -> attachmentService.upload(incidentId, null, file));

        verify(imageStorage, never()).upload(any(), any(), any());
        verify(persistenceService, never()).saveCloudinaryImage(any(), any(), any(), any(), any());
    }
}

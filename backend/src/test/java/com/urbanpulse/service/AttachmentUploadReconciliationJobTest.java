package com.urbanpulse.service;

import com.urbanpulse.entity.AttachmentUploadReservation;
import com.urbanpulse.repository.AttachmentUploadReservationRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AttachmentUploadReconciliationJobTest {
    @Test
    @SuppressWarnings("unchecked")
    void recordsFailedRemoteDeleteAndLeavesReservationForRetry() {
        AttachmentUploadReservationRepository repository = mock(AttachmentUploadReservationRepository.class);
        AttachmentUploadReservationService reservationService = mock(AttachmentUploadReservationService.class);
        ObjectProvider<ImageStorage> storageProvider = mock(ObjectProvider.class);
        ImageStorage imageStorage = mock(ImageStorage.class);
        UUID incidentId = UUID.randomUUID();
        String publicId = "urbanpulse/incidents/" + incidentId + "/" + UUID.randomUUID();
        AttachmentUploadReservation reservation = new AttachmentUploadReservation();
        reservation.setPublicId(publicId);
        reservation.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        RuntimeException deletionFailure = new RuntimeException("Cloudinary timeout");

        when(repository.findTop50ByExpiresAtLessThanEqualOrderByExpiresAtAsc(any(LocalDateTime.class)))
                .thenReturn(Collections.singletonList(reservation));
        when(storageProvider.getIfAvailable()).thenReturn(imageStorage);
        org.mockito.Mockito.doThrow(deletionFailure).when(imageStorage).delete(publicId);

        new AttachmentUploadReconciliationJob(repository, reservationService, storageProvider)
                .reconcileExpiredUploads();

        verify(reservationService).recordCleanupFailure(publicId, deletionFailure);
        verify(reservationService, never()).removeAfterSuccessfulCleanup(publicId);
    }
}

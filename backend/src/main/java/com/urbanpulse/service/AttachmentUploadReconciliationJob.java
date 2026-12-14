package com.urbanpulse.service;

import com.urbanpulse.entity.AttachmentUploadReservation;
import com.urbanpulse.repository.AttachmentUploadReservationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/** Deletes abandoned Cloudinary uploads and retries failures from compensating cleanup. */
@Component
public class AttachmentUploadReconciliationJob {
    private static final Logger log = LoggerFactory.getLogger(AttachmentUploadReconciliationJob.class);

    private final AttachmentUploadReservationRepository reservationRepository;
    private final AttachmentUploadReservationService reservationService;
    private final ObjectProvider<ImageStorage> imageStorageProvider;

    public AttachmentUploadReconciliationJob(AttachmentUploadReservationRepository reservationRepository,
                                              AttachmentUploadReservationService reservationService,
                                              ObjectProvider<ImageStorage> imageStorageProvider) {
        this.reservationRepository = reservationRepository;
        this.reservationService = reservationService;
        this.imageStorageProvider = imageStorageProvider;
    }

    @Scheduled(fixedDelay = 60000L)
    public void reconcileExpiredUploads() {
        ImageStorage imageStorage = imageStorageProvider.getIfAvailable();
        if (imageStorage == null) return;
        List<AttachmentUploadReservation> expired = reservationRepository
                .findTop50ByExpiresAtLessThanEqualOrderByExpiresAtAsc(LocalDateTime.now());
        for (AttachmentUploadReservation reservation : expired) {
            try {
                imageStorage.delete(reservation.getPublicId());
                reservationService.removeAfterSuccessfulCleanup(reservation.getPublicId());
            } catch (RuntimeException failure) {
                try {
                    reservationService.recordCleanupFailure(reservation.getPublicId(), failure);
                } catch (RuntimeException persistenceFailure) {
                    failure.addSuppressed(persistenceFailure);
                }
                log.warn("Cloudinary cleanup for {} failed; the reservation remains queued for retry.",
                        reservation.getPublicId(), failure);
            }
        }
    }
}

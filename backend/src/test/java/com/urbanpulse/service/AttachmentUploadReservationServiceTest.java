package com.urbanpulse.service;

import com.urbanpulse.entity.Incident;
import com.urbanpulse.repository.AttachmentRepository;
import com.urbanpulse.repository.AttachmentUploadReservationRepository;
import com.urbanpulse.repository.IncidentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AttachmentUploadReservationServiceTest {
    private AttachmentRepository attachmentRepository;
    private AttachmentUploadReservationRepository reservationRepository;
    private IncidentRepository incidentRepository;
    private AttachmentUploadReservationService reservationService;
    private UUID incidentId;

    @BeforeEach
    void setUp() {
        attachmentRepository = mock(AttachmentRepository.class);
        reservationRepository = mock(AttachmentUploadReservationRepository.class);
        incidentRepository = mock(IncidentRepository.class);
        reservationService = new AttachmentUploadReservationService(
                attachmentRepository, reservationRepository, incidentRepository);
        incidentId = UUID.randomUUID();
        when(incidentRepository.findByIdForUpdate(incidentId)).thenReturn(Optional.of(new Incident()));
    }

    @Test
    void rejectsReservationWhenConfirmedAndPendingUploadsAlreadyUseFourSlots() {
        when(attachmentRepository.countByIncidentId(incidentId)).thenReturn(3L);
        when(reservationRepository.countByIncidentIdAndExpiresAtAfter(
                org.mockito.ArgumentMatchers.eq(incidentId), any(LocalDateTime.class))).thenReturn(1L);

        assertThrows(IllegalArgumentException.class,
                () -> reservationService.reserve(incidentId, "urbanpulse/incidents/" + incidentId + "/" + UUID.randomUUID()));

        verify(reservationRepository, never()).saveAndFlush(any());
    }

    @Test
    void reservesOneOfFourRemainingSlotsAtomically() {
        when(attachmentRepository.countByIncidentId(incidentId)).thenReturn(2L);
        when(reservationRepository.countByIncidentIdAndExpiresAtAfter(
                org.mockito.ArgumentMatchers.eq(incidentId), any(LocalDateTime.class))).thenReturn(1L);

        reservationService.reserve(incidentId,
                "urbanpulse/incidents/" + incidentId + "/" + UUID.randomUUID());

        verify(incidentRepository).findByIdForUpdate(incidentId);
        verify(reservationRepository).saveAndFlush(any());
    }
}

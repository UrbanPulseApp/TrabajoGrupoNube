package com.urbanpulse.context.repository;

import com.urbanpulse.context.entity.ExternalObservation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ExternalObservationRepository extends JpaRepository<ExternalObservation, UUID> {
}

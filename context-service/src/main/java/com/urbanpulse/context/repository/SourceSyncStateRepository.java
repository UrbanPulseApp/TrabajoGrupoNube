package com.urbanpulse.context.repository;

import com.urbanpulse.context.entity.SourceSyncState;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface SourceSyncStateRepository extends JpaRepository<SourceSyncState, UUID> {

    Optional<SourceSyncState> findBySource(String source);
}

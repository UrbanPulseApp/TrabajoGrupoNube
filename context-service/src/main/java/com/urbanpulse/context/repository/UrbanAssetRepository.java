package com.urbanpulse.context.repository;

import com.urbanpulse.context.entity.UrbanAsset;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface UrbanAssetRepository extends JpaRepository<UrbanAsset, UUID> {

    List<UrbanAsset> findBySource(String source);
}

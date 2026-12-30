package com.urbanpulse.context.repository;

import com.urbanpulse.context.entity.UrbanArea;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface UrbanAreaRepository extends JpaRepository<UrbanArea, UUID> {

    List<UrbanArea> findBySource(String source);
}

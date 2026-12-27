package com.urbanpulse.context.repository;

import com.urbanpulse.context.entity.WeatherStation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface WeatherStationRepository extends JpaRepository<WeatherStation, UUID> {
}

package com.urbanpulse.repository;

import com.urbanpulse.dto.MapIncidentResponse;
import com.urbanpulse.entity.Incident;
import org.springframework.data.jpa.domain.Specification;

import java.util.List;

/** Map query of {@link IncidentRepository}: it only reads the columns that the map paints (ADR-24). */
public interface IncidentMapQueries {

    List<MapIncidentResponse> findNewestForMap(Specification<Incident> specification, int limit);
}

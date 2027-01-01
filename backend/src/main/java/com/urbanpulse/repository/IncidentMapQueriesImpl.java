package com.urbanpulse.repository;

import com.urbanpulse.dto.MapIncidentResponse;
import com.urbanpulse.entity.Incident;
import org.springframework.data.jpa.domain.Specification;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;
import javax.persistence.criteria.CriteriaBuilder;
import javax.persistence.criteria.CriteriaQuery;
import javax.persistence.criteria.Predicate;
import javax.persistence.criteria.Root;
import java.util.List;

public class IncidentMapQueriesImpl implements IncidentMapQueries {

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public List<MapIncidentResponse> findNewestForMap(Specification<Incident> specification, int limit) {
        CriteriaBuilder builder = entityManager.getCriteriaBuilder();
        CriteriaQuery<MapIncidentResponse> query = builder.createQuery(MapIncidentResponse.class);
        Root<Incident> incident = query.from(Incident.class);
        query.select(builder.construct(MapIncidentResponse.class,
                incident.get("id"), incident.get("title"), incident.get("category"), incident.get("status"),
                incident.get("createdAt"), incident.get("latitude"), incident.get("longitude"),
                incident.get("reportCount")));
        Predicate predicate = specification.toPredicate(incident, query, builder);
        if (predicate != null) {
            query.where(predicate);
        }
        // The id breaks ties, so the same incidents are left out every time.
        query.orderBy(builder.desc(incident.get("createdAt")), builder.asc(incident.get("id")));
        return entityManager.createQuery(query).setMaxResults(limit).getResultList();
    }
}

package com.urbanpulse.service;

import com.urbanpulse.entity.Assignment;
import com.urbanpulse.entity.Incident;
import com.urbanpulse.entity.UrbanContext;
import com.urbanpulse.enums.AssignmentStatus;
import com.urbanpulse.enums.IncidentStatus;
import org.springframework.data.jpa.domain.Specification;

import javax.persistence.criteria.CriteriaBuilder;
import javax.persistence.criteria.CriteriaQuery;
import javax.persistence.criteria.Predicate;
import javax.persistence.criteria.Root;
import javax.persistence.criteria.Subquery;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The only translation of the common filters to a query. The list, the map and the panel indicators
 * share it, so their numbers always match (D-F1-02, ADR-23).
 */
public final class IncidentSpecifications {

    private IncidentSpecifications() {
    }

    public static Specification<Incident> matching(IncidentFilter filter) {
        return (incident, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            // The merged ones only count when asked for: the incident that absorbed them does (ADR-27).
            if (filter.getStatuses().isEmpty()) {
                predicates.add(builder.notEqual(incident.get("status"), IncidentStatus.MERGED));
            } else {
                predicates.add(incident.get("status").in(filter.getStatuses()));
            }
            if (!filter.getCategories().isEmpty()) {
                predicates.add(builder.lower(incident.get("category")).in(filter.getCategories()));
            }
            if (filter.getDistrict() != null) {
                predicates.add(inDistrict(filter.getDistrict(), incident, query, builder));
            }
            if (filter.getText() != null) {
                String term = "%" + filter.getText() + "%";
                predicates.add(builder.or(
                        builder.like(builder.lower(incident.get("title")), term),
                        builder.like(builder.lower(incident.get("description")), term)));
            }
            if (filter.getFrom() != null) {
                predicates.add(builder.greaterThanOrEqualTo(incident.get("createdAt"), filter.getFrom()));
            }
            if (filter.getTo() != null) {
                predicates.add(builder.lessThanOrEqualTo(incident.get("createdAt"), filter.getTo()));
            }
            if (filter.getMinReports() != null) {
                predicates.add(builder.greaterThanOrEqualTo(incident.get("reportCount"), filter.getMinReports()));
            }
            if (filter.getTechnicianId() != null) {
                predicates.add(assignedTo(filter.getTechnicianId(), incident, query, builder));
            }
            return builder.and(predicates.toArray(new Predicate[0]));
        };
    }

    public static Specification<Incident> within(double minLatitude, double maxLatitude,
                                                 double minLongitude, double maxLongitude) {
        return (incident, query, builder) -> builder.and(
                builder.between(incident.get("latitude"), minLatitude, maxLatitude),
                builder.between(incident.get("longitude"), minLongitude, maxLongitude));
    }

    // The district belongs to the urban context, which may be missing or incomplete (RF26).
    private static Predicate inDistrict(String district, Root<Incident> incident, CriteriaQuery<?> query,
                                        CriteriaBuilder builder) {
        boolean withoutDistrict = IncidentFilter.NO_DISTRICT.equals(district);
        Subquery<UUID> subquery = query.subquery(UUID.class);
        Root<UrbanContext> context = subquery.from(UrbanContext.class);
        subquery.select(context.get("incidentId")).where(
                builder.equal(context.get("incidentId"), incident.get("id")),
                withoutDistrict ? builder.isNotNull(context.get("district"))
                        : builder.equal(builder.lower(context.get("district")), district));
        return withoutDistrict ? builder.not(builder.exists(subquery)) : builder.exists(subquery);
    }

    private static Predicate assignedTo(UUID technicianId, Root<Incident> incident, CriteriaQuery<?> query,
                                        CriteriaBuilder builder) {
        Subquery<UUID> subquery = query.subquery(UUID.class);
        Root<Assignment> assignment = subquery.from(Assignment.class);
        subquery.select(assignment.get("id")).where(
                builder.equal(assignment.get("incidentId"), incident.get("id")),
                builder.equal(assignment.get("technicianId"), technicianId),
                builder.equal(assignment.get("status"), AssignmentStatus.ACTIVE));
        return builder.exists(subquery);
    }
}

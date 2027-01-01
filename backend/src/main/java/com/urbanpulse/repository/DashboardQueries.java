package com.urbanpulse.repository;

import com.urbanpulse.dto.GroupCount;
import com.urbanpulse.dto.ReportedIncidentResponse;
import com.urbanpulse.entity.Assignment;
import com.urbanpulse.entity.Incident;
import com.urbanpulse.entity.StatusChange;
import com.urbanpulse.entity.UrbanContext;
import com.urbanpulse.enums.AssignmentStatus;
import com.urbanpulse.enums.IncidentStatus;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;
import javax.persistence.criteria.CriteriaBuilder;
import javax.persistence.criteria.CriteriaQuery;
import javax.persistence.criteria.Expression;
import javax.persistence.criteria.Predicate;
import javax.persistence.criteria.Root;
import javax.persistence.criteria.Subquery;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Aggregates of the municipal panel, calculated by the database. They all take the same specification
 * as the list and the map, so the numbers match what the operator sees (D-F1-02).
 */
@Repository
public class DashboardQueries {

    @PersistenceContext
    private EntityManager entityManager;

    public Map<IncidentStatus, Long> countByStatus(Specification<Incident> specification) {
        CriteriaBuilder builder = entityManager.getCriteriaBuilder();
        CriteriaQuery<Object[]> query = builder.createQuery(Object[].class);
        Root<Incident> incident = query.from(Incident.class);
        query.multiselect(incident.get("status"), builder.count(incident))
                .where(specification.toPredicate(incident, query, builder))
                .groupBy(incident.get("status"));
        return toMap(IncidentStatus.class, entityManager.createQuery(query).getResultList());
    }

    public List<GroupCount> countByCategory(Specification<Incident> specification) {
        CriteriaBuilder builder = entityManager.getCriteriaBuilder();
        CriteriaQuery<Object[]> query = builder.createQuery(Object[].class);
        Root<Incident> incident = query.from(Incident.class);
        query.multiselect(incident.get("category"), builder.count(incident))
                .where(specification.toPredicate(incident, query, builder))
                .groupBy(incident.get("category"));
        return toGroups(entityManager.createQuery(query).getResultList());
    }

    /** Only the incidents with a known district: the urban context may be missing or incomplete (RF26). */
    public List<GroupCount> countByDistrict(Specification<Incident> specification) {
        CriteriaBuilder builder = entityManager.getCriteriaBuilder();
        CriteriaQuery<Object[]> query = builder.createQuery(Object[].class);
        Root<Incident> incident = query.from(Incident.class);
        Root<UrbanContext> context = query.from(UrbanContext.class);
        query.multiselect(context.get("district"), builder.count(incident))
                .where(builder.equal(context.get("incidentId"), incident.get("id")),
                        builder.isNotNull(context.get("district")),
                        specification.toPredicate(incident, query, builder))
                .groupBy(context.get("district"));
        return toGroups(entityManager.createQuery(query).getResultList());
    }

    /**
     * Incidents that reached a status for the first time within a period, and the average time since they
     * were created. Going back to that status later (for example, after reopening) does not count again.
     */
    public FirstTransitions firstTransitionsTo(IncidentStatus status, LocalDateTime from, LocalDateTime to,
                                               Specification<Incident> specification) {
        CriteriaBuilder builder = entityManager.getCriteriaBuilder();
        CriteriaQuery<Object[]> query = builder.createQuery(Object[].class);
        Root<Incident> incident = query.from(Incident.class);
        Root<StatusChange> change = query.from(StatusChange.class);

        Subquery<UUID> earlier = query.subquery(UUID.class);
        Root<StatusChange> previous = earlier.from(StatusChange.class);
        earlier.select(previous.get("id")).where(
                builder.equal(previous.get("incidentId"), change.get("incidentId")),
                builder.equal(previous.get("newStatus"), status),
                builder.lessThan(previous.<LocalDateTime>get("changedAt"), change.<LocalDateTime>get("changedAt")));

        List<Predicate> predicates = new ArrayList<>();
        predicates.add(builder.equal(change.get("incidentId"), incident.get("id")));
        predicates.add(builder.equal(change.get("newStatus"), status));
        predicates.add(builder.not(builder.exists(earlier)));
        if (from != null) {
            predicates.add(builder.greaterThanOrEqualTo(change.get("changedAt"), from));
        }
        if (to != null) {
            predicates.add(builder.lessThanOrEqualTo(change.get("changedAt"), to));
        }
        predicates.add(specification.toPredicate(incident, query, builder));

        Expression<Double> seconds = builder.diff(epoch(builder, change.get("changedAt")),
                epoch(builder, incident.get("createdAt")));
        query.multiselect(builder.countDistinct(incident), builder.avg(seconds))
                .where(predicates.toArray(new Predicate[0]));
        Object[] row = entityManager.createQuery(query).getSingleResult();
        return new FirstTransitions((Long) row[0], (Double) row[1]);
    }

    public List<ReportedIncidentResponse> findMostReported(Specification<Incident> specification, int minReports,
                                                           int limit) {
        CriteriaBuilder builder = entityManager.getCriteriaBuilder();
        CriteriaQuery<ReportedIncidentResponse> query = builder.createQuery(ReportedIncidentResponse.class);
        Root<Incident> incident = query.from(Incident.class);
        query.select(builder.construct(ReportedIncidentResponse.class,
                        incident.get("id"), incident.get("title"), incident.get("category"),
                        incident.get("status"), incident.get("createdAt"), incident.get("reportCount")))
                .where(builder.greaterThanOrEqualTo(incident.get("reportCount"), minReports),
                        specification.toPredicate(incident, query, builder))
                .orderBy(builder.desc(incident.get("reportCount")), builder.desc(incident.get("lastReportedAt")),
                        builder.asc(incident.get("id")));
        return entityManager.createQuery(query).setMaxResults(limit).getResultList();
    }

    public Map<AssignmentStatus, Long> countAssignmentsByStatus(UUID technicianId,
                                                                Specification<Incident> specification) {
        CriteriaBuilder builder = entityManager.getCriteriaBuilder();
        CriteriaQuery<Object[]> query = builder.createQuery(Object[].class);
        Root<Incident> incident = query.from(Incident.class);
        Root<Assignment> assignment = query.from(Assignment.class);
        query.multiselect(assignment.get("status"), builder.count(assignment))
                .where(builder.equal(assignment.get("incidentId"), incident.get("id")),
                        builder.equal(assignment.get("technicianId"), technicianId),
                        specification.toPredicate(incident, query, builder))
                .groupBy(assignment.get("status"));
        return toMap(AssignmentStatus.class, entityManager.createQuery(query).getResultList());
    }

    private static Expression<Double> epoch(CriteriaBuilder builder, Expression<LocalDateTime> date) {
        return builder.function("date_part", Double.class, builder.literal("epoch"), date);
    }

    // Every status is present, also those without incidents.
    private static <E extends Enum<E>> Map<E, Long> toMap(Class<E> type, List<Object[]> rows) {
        Map<E, Long> counts = new EnumMap<>(type);
        for (E value : type.getEnumConstants()) {
            counts.put(value, 0L);
        }
        rows.forEach(row -> counts.put(type.cast(row[0]), (Long) row[1]));
        return counts;
    }

    private static List<GroupCount> toGroups(List<Object[]> rows) {
        return rows.stream().map(row -> new GroupCount((String) row[0], (Long) row[1]))
                .collect(Collectors.toList());
    }

    /** Result of {@link #firstTransitionsTo}. */
    public static final class FirstTransitions {

        private final long count;
        private final Double averageSeconds;

        FirstTransitions(long count, Double averageSeconds) {
            this.count = count;
            this.averageSeconds = averageSeconds;
        }

        public long getCount() { return count; }

        /** Average in hours with one decimal, or null when there is none. */
        public Double getAverageHours() {
            return averageSeconds == null ? null : Math.round(averageSeconds / 360.0) / 10.0;
        }
    }
}

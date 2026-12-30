package com.urbanpulse.service;

import com.urbanpulse.cache.CacheConfiguration;
import com.urbanpulse.dto.DashboardSummaryResponse;
import com.urbanpulse.dto.GroupCount;
import com.urbanpulse.entity.Incident;
import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.repository.DashboardQueries;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Calculates the indicators of the municipal panel in the database (D-F1-02, ADR-23). */
@Component
public class DashboardSummaryCalculator {

    static final int MOST_REPORTED_LIMIT = 5;
    static final int SEVERAL_REPORTS = 2;

    private static final Comparator<GroupCount> LARGEST_FIRST_UNKNOWN_LAST = Comparator
            .comparing((GroupCount group) -> group.getName() == null)
            .thenComparing(Comparator.comparingLong(GroupCount::getCount).reversed())
            .thenComparing(GroupCount::getName, Comparator.nullsLast(Comparator.naturalOrder()));

    private final DashboardQueries queries;

    public DashboardSummaryCalculator(DashboardQueries queries) {
        this.queries = queries;
    }

    /**
     * @param technicianId technician who asks, to add their own assignments, or null for the other roles
     */
    @Cacheable(cacheNames = CacheConfiguration.DASHBOARD_SUMMARY, keyGenerator = "dashboardCacheKeyGenerator")
    // One snapshot for all the queries: a change halfway cannot make the indicators contradict each other.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public DashboardSummaryResponse calculate(IncidentFilter filter, UUID technicianId) {
        Specification<Incident> matching = IncidentSpecifications.matching(filter);
        DashboardSummaryResponse summary = new DashboardSummaryResponse();
        summary.setCalculatedAt(LocalDateTime.now());

        summary.setByStatus(queries.countByStatus(matching));
        summary.getByStatus().forEach((status, count) -> {
            summary.setTotal(summary.getTotal() + count);
            summary.setActive(summary.getActive() + (status.isActive() ? count : 0));
        });
        summary.setByCategory(sorted(queries.countByCategory(matching)));
        summary.setByDistrict(withUnknownDistrict(queries.countByDistrict(matching), summary.getTotal()));
        summary.setMostReported(queries.findMostReported(matching, SEVERAL_REPORTS, MOST_REPORTED_LIMIT));

        addActivity(summary, filter);
        if (technicianId != null) {
            summary.setMyAssignments(queries.countAssignmentsByStatus(technicianId,
                    IncidentSpecifications.matching(filter.regardlessOfStatus().regardlessOfTechnician())));
        }
        return summary;
    }

    /**
     * Work of the period. The status filter does not apply, because it describes the incidents as they are
     * now, and the dates are those of each event: an incident of January resolved in February is a
     * resolution of February.
     */
    private void addActivity(DashboardSummaryResponse summary, IncidentFilter filter) {
        IncidentFilter anyStatus = filter.regardlessOfStatus();
        Specification<Incident> anyDate = IncidentSpecifications.matching(anyStatus.regardlessOfDates());

        summary.setCreated(queries.countByStatus(IncidentSpecifications.matching(anyStatus)).values().stream()
                .mapToLong(Long::longValue).sum());
        summary.setAverageHoursToValidation(queries.firstTransitionsTo(IncidentStatus.VALIDATED,
                filter.getFrom(), filter.getTo(), anyDate).getAverageHours());
        DashboardQueries.FirstTransitions resolutions = queries.firstTransitionsTo(IncidentStatus.RESOLVED,
                filter.getFrom(), filter.getTo(), anyDate);
        summary.setResolved(resolutions.getCount());
        summary.setAverageHoursToResolution(resolutions.getAverageHours());
    }

    private List<GroupCount> withUnknownDistrict(List<GroupCount> districts, long total) {
        List<GroupCount> groups = new ArrayList<>(districts);
        long unknown = total - districts.stream().mapToLong(GroupCount::getCount).sum();
        if (unknown > 0) {
            groups.add(new GroupCount(null, unknown));
        }
        return sorted(groups);
    }

    private List<GroupCount> sorted(List<GroupCount> groups) {
        List<GroupCount> result = new ArrayList<>(groups);
        result.sort(LARGEST_FIRST_UNKNOWN_LAST);
        return result;
    }
}

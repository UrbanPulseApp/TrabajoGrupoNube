package com.urbanpulse.service;

import com.urbanpulse.dto.DashboardSummaryResponse;
import com.urbanpulse.dto.IncidentFilterRequest;
import com.urbanpulse.enums.Role;
import org.springframework.stereotype.Service;

import java.util.UUID;

/** Indicators of the municipal panel for the user of the session (ADR-23). */
@Service
public class DashboardService {

    private final IncidentFilterResolver filterResolver;
    private final CurrentUserProvider currentUserProvider;
    private final DashboardSummaryCalculator calculator;

    public DashboardService(IncidentFilterResolver filterResolver, CurrentUserProvider currentUserProvider,
                            DashboardSummaryCalculator calculator) {
        this.filterResolver = filterResolver;
        this.currentUserProvider = currentUserProvider;
        this.calculator = calculator;
    }

    public DashboardSummaryResponse getSummary(IncidentFilterRequest filters) {
        UUID technicianId = currentUserProvider.getCurrentActor()
                .filter(actor -> actor.getRole() == Role.TECHNICIAN)
                .map(AuthenticatedActor::getId)
                .orElse(null);
        return calculator.calculate(filterResolver.resolve(filters), technicianId);
    }
}

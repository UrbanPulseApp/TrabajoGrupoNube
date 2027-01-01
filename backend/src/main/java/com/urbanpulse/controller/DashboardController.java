package com.urbanpulse.controller;

import com.urbanpulse.dto.DashboardSummaryResponse;
import com.urbanpulse.dto.IncidentFilterRequest;
import com.urbanpulse.service.DashboardService;
import org.springdoc.api.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/summary")
    public ResponseEntity<DashboardSummaryResponse> getSummary(
            @ParameterObject @ModelAttribute IncidentFilterRequest filters) {
        return ResponseEntity.ok(dashboardService.getSummary(filters));
    }
}

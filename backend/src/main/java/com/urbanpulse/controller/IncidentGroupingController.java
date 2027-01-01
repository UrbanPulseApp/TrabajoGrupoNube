package com.urbanpulse.controller;

import com.urbanpulse.dto.GroupingSuggestionResponse;
import com.urbanpulse.dto.IncidentResponse;
import com.urbanpulse.dto.MergeIncidentsRequest;
import com.urbanpulse.dto.ReportResponse;
import com.urbanpulse.dto.SplitIncidentRequest;
import com.urbanpulse.service.GroupingSuggestionService;
import com.urbanpulse.service.IncidentGroupingService;
import com.urbanpulse.service.ReportService;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.validation.Valid;
import java.util.List;
import java.util.UUID;

/** Which reports belong to each incident, decided by an operator (ADR-26 and ADR-27). */
@RestController
@RequestMapping("/api/incidents")
public class IncidentGroupingController {

    private final IncidentGroupingService groupingService;
    private final GroupingSuggestionService suggestionService;
    private final ReportService reportService;

    public IncidentGroupingController(IncidentGroupingService groupingService,
                                      GroupingSuggestionService suggestionService,
                                      ReportService reportService) {
        this.groupingService = groupingService;
        this.suggestionService = suggestionService;
        this.reportService = reportService;
    }

    @GetMapping("/{id}/reports")
    public ResponseEntity<Page<ReportResponse>> getReports(@PathVariable UUID id,
                                                           @RequestParam(defaultValue = "0") int page,
                                                           @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(reportService.getByIncident(id, page, size));
    }

    @GetMapping("/{id}/grouping-suggestions")
    public ResponseEntity<List<GroupingSuggestionResponse>> getSuggestions(@PathVariable UUID id) {
        return ResponseEntity.ok(suggestionService.findSuggestions(id));
    }

    @PostMapping("/{id}/grouping-suggestions/{candidateId}/dismiss")
    public ResponseEntity<Void> dismissSuggestion(@PathVariable UUID id, @PathVariable UUID candidateId) {
        suggestionService.dismiss(id, candidateId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{targetId}/merge")
    public ResponseEntity<IncidentResponse> merge(@PathVariable UUID targetId,
                                                  @Valid @RequestBody MergeIncidentsRequest request) {
        return ResponseEntity.ok(groupingService.merge(targetId, request));
    }

    @PostMapping("/{id}/split")
    public ResponseEntity<IncidentResponse> split(@PathVariable UUID id,
                                                  @Valid @RequestBody SplitIncidentRequest request) {
        return ResponseEntity.ok(groupingService.split(id, request));
    }
}

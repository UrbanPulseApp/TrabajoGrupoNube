package com.urbanpulse.controller;

import com.urbanpulse.dto.TechnicianResponse;
import com.urbanpulse.service.UserService;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Active technicians for the assignment form (RF11). It has its own path because
 * {@code /api/users/**} is public.
 */
@RestController
@RequestMapping("/api/technicians")
public class TechnicianController {

    private final UserService userService;

    public TechnicianController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    public ResponseEntity<Page<TechnicianResponse>> getActiveTechnicians(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(userService.findActiveTechnicians(page, size));
    }
}

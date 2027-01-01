package com.urbanpulse.service;

import com.urbanpulse.dto.IncidentFilterRequest;
import com.urbanpulse.enums.Role;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Validates and normalizes the common filters. "Assigned to me" always means the user of the session,
 * never an identifier sent by the client, and only the municipal staff can use it (ADR-23).
 */
@Component
public class IncidentFilterResolver {

    private static final Set<Role> STAFF = EnumSet.of(Role.OPERATOR, Role.TECHNICIAN, Role.ADMIN);

    private final CurrentUserProvider currentUserProvider;

    public IncidentFilterResolver(CurrentUserProvider currentUserProvider) {
        this.currentUserProvider = currentUserProvider;
    }

    public IncidentFilter resolve(IncidentFilterRequest request) {
        if (request.getFrom() != null && request.getTo() != null && request.getFrom().isAfter(request.getTo())) {
            throw new IllegalArgumentException("La fecha inicial no puede ser posterior a la fecha final");
        }
        if (request.getMinReports() != null && request.getMinReports() < 1) {
            throw new IllegalArgumentException("minReports debe ser mayor o igual que 1");
        }
        return new IncidentFilter(
                present(request.getStatus()),
                present(request.getCategory()).stream().map(this::normalize).filter(Objects::nonNull)
                        .collect(Collectors.toSet()),
                normalize(request.getDistrict()),
                normalize(request.getQ()),
                request.getFrom(),
                request.getTo(),
                Boolean.TRUE.equals(request.getAssignedToMe()) ? requireStaffId() : null,
                request.getMinReports());
    }

    private UUID requireStaffId() {
        AuthenticatedActor actor = currentUserProvider.getCurrentActor()
                .orElseThrow(() -> new AuthenticationCredentialsNotFoundException("assignedToMe needs a session"));
        if (!STAFF.contains(actor.getRole())) {
            throw new AccessDeniedException("assignedToMe is only for the municipal staff");
        }
        return actor.getId();
    }

    // An empty parameter (?status=) does not filter.
    private <T> Collection<T> present(List<T> values) {
        return values == null ? Collections.emptyList()
                : values.stream().filter(Objects::nonNull).collect(Collectors.toList());
    }

    private String normalize(String value) {
        return StringUtils.hasText(value) ? value.trim().toLowerCase() : null;
    }
}

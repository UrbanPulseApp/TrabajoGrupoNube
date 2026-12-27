package com.urbanpulse.audit.pagination;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Common pagination contract for bulk reads (ADR-20, RA1). Copied from the monolith's
 * {@code com.urbanpulse.pagination}: each service replicates it instead of sharing a library, so
 * any change to the defaults or limits must be applied in every service. The only difference is
 * the tie-breaker, because audit events are identified by {@code eventId}.
 *
 * <p>{@code page} starts at 0, {@code size} defaults to 20 and is capped at 100. Every page is
 * ordered with {@code eventId} as the last criterion, so events with the same {@code occurredAt}
 * keep the same order between requests and are never repeated or skipped across pages.
 */
public final class PageParameters {

    public static final int DEFAULT_PAGE = 0;
    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;

    /** Unique column added as the final sort criterion. */
    static final String TIE_BREAKER = "eventId";

    private PageParameters() {
    }

    /**
     * Validates the requested page and builds a {@link Pageable} with a stable order.
     *
     * @throws IllegalArgumentException if {@code page} is negative or {@code size} is out of range
     *                                  (answered as 400 by GlobalExceptionHandler)
     */
    public static Pageable of(int page, int size, Sort sort) {
        if (page < 0) {
            throw new IllegalArgumentException("page debe ser mayor o igual que 0");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new IllegalArgumentException("size debe estar entre 1 y " + MAX_SIZE);
        }
        return PageRequest.of(page, size, stable(sort));
    }

    static Sort stable(Sort sort) {
        Sort base = sort == null ? Sort.unsorted() : sort;
        if (base.getOrderFor(TIE_BREAKER) != null) {
            return base;
        }
        return base.and(Sort.by(Sort.Direction.ASC, TIE_BREAKER));
    }
}

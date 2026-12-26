package com.urbanpulse.audit.tracing;

import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * Resolves the {@code X-Request-ID} of every HTTP request (ADR-21).
 *
 * <p>It runs first in the chain, before Spring Security, so successful responses, validation
 * errors and 401/403 responses all carry the same value. The header is set before the rest of
 * the chain runs, because once the body starts being written headers can no longer be added.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String requestId = RequestId.acceptOrGenerate(request.getHeader(RequestId.HEADER));

        request.setAttribute(RequestId.ATTRIBUTE, requestId);
        response.setHeader(RequestId.HEADER, requestId);
        MDC.put(RequestId.MDC_KEY, requestId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            // Server threads are reused: without this the next request on the thread would log
            // with a stale id.
            MDC.remove(RequestId.MDC_KEY);
        }
    }
}

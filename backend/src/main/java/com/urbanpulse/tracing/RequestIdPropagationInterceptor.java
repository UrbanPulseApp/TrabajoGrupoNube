package com.urbanpulse.tracing;

import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

import java.io.IOException;

/**
 * Copies the current request's {@code X-Request-ID} to outgoing REST calls, so the called service
 * (for example the external context service, #127) logs the same identifier (ADR-21).
 *
 * <p>An id already set explicitly by the caller is kept. Outside an HTTP request (scheduled jobs)
 * no header is added and the called service generates its own.
 */
public class RequestIdPropagationInterceptor implements ClientHttpRequestInterceptor {

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body,
                                        ClientHttpRequestExecution execution) throws IOException {
        if (!request.getHeaders().containsKey(RequestId.HEADER)) {
            RequestId.current().ifPresent(id -> request.getHeaders().set(RequestId.HEADER, id));
        }
        return execution.execute(request, body);
    }
}

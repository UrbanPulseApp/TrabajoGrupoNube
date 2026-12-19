package com.urbanpulse.security.token;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

import java.io.IOException;

/**
 * Adds the monolith's technical token ({@code Authorization: Bearer ...}) to the calls of one
 * REST client. Register it only on the client of the service it is meant for, never globally:
 * the token must not travel to any other host.
 *
 * <pre>
 * restTemplateBuilder
 *     .rootUri(contextServiceUrl)
 *     .additionalInterceptors(new ServiceAuthorizationInterceptor(
 *         serviceTokenProvider, TokenAudience.CONTEXT, TokenClaims.SCOPE_CONTEXT_READ))
 *     .build();
 * </pre>
 */
public class ServiceAuthorizationInterceptor implements ClientHttpRequestInterceptor {

    private final ServiceTokenProvider tokenProvider;
    private final TokenAudience audience;
    private final String scope;

    public ServiceAuthorizationInterceptor(ServiceTokenProvider tokenProvider, TokenAudience audience, String scope) {
        this.tokenProvider = tokenProvider;
        this.audience = audience;
        this.scope = scope;
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body,
                                        ClientHttpRequestExecution execution) throws IOException {
        if (!request.getHeaders().containsKey(HttpHeaders.AUTHORIZATION)) {
            request.getHeaders().setBearerAuth(tokenProvider.tokenFor(audience, scope));
        }
        return execution.execute(request, body);
    }
}

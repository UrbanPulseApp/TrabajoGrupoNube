package com.urbanpulse.tracing;

import org.springframework.boot.web.client.RestTemplateCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Registers {@link RequestIdPropagationInterceptor} on every {@code RestTemplate} built through
 * Spring's {@code RestTemplateBuilder}. Clients must be created with the builder (not with
 * {@code new RestTemplate()}) to propagate the header automatically.
 */
@Configuration
public class RequestIdConfiguration {

    @Bean
    public RestTemplateCustomizer requestIdPropagationCustomizer() {
        return restTemplate -> restTemplate.getInterceptors().add(new RequestIdPropagationInterceptor());
    }
}

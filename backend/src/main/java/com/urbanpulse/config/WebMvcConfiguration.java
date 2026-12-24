package com.urbanpulse.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.PathMatchConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebMvcConfiguration implements WebMvcConfigurer {

    /**
     * Spring MVC 5 also serves "/path/" with the controller mapped to "/path", but the role rules
     * in {@link SecurityConfiguration} only match the exact path. Without this, a trailing slash
     * would skip the role check and leave only the "any authenticated user" rule.
     * Spring 6 already disables this match by default.
     */
    @Override
    public void configurePathMatch(PathMatchConfigurer configurer) {
        configurer.setUseTrailingSlashMatch(false);
    }
}

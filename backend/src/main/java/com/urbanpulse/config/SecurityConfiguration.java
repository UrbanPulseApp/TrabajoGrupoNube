package com.urbanpulse.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanpulse.dto.ApiError;
import com.urbanpulse.service.UserService;
import com.urbanpulse.tracing.RequestId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.builders.AuthenticationManagerBuilder;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configuration.WebSecurityConfigurerAdapter;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;

import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

@Configuration
@EnableWebSecurity
public class SecurityConfiguration extends WebSecurityConfigurerAdapter {

    /**
     * Actuator endpoints that reveal internal metrics. They are anonymous only when the
     * local load-testing profile enables {@code urbanpulse.observability.public-metrics}.
     */
    private static final String[] METRICS_ENDPOINTS = {
            "/actuator/info", "/actuator/metrics", "/actuator/metrics/**", "/actuator/prometheus"
    };

    /**
     * Roles allowed to create notifications or mark them as read. AUDITOR is deliberately
     * excluded because it is a read-only role in the monolith (ADR-37).
     */
    private static final String[] NOTIFICATION_WRITERS = {
            "CITIZEN", "OPERATOR", "TECHNICIAN", "ADMIN", "ANALYST"
    };

    private final UserService userService;
    private final ObjectMapper objectMapper;
    private final PasswordEncoder passwordEncoder;
    private final boolean publicMetrics;

    public SecurityConfiguration(UserService userService, ObjectMapper objectMapper, PasswordEncoder passwordEncoder,
                                 @Value("${urbanpulse.observability.public-metrics:false}") boolean publicMetrics) {
        this.userService = userService;
        this.objectMapper = objectMapper;
        this.passwordEncoder = passwordEncoder;
        this.publicMetrics = publicMetrics;
    }

    @Bean
    public SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    public SessionAuthenticationStrategy sessionAuthenticationStrategy() {
        return new ChangeSessionIdAuthenticationStrategy();
    }

    @Bean
    public AuthenticationEntryPoint apiAuthenticationEntryPoint() {
        return (request, response, exception) -> writeSecurityError(request, response, HttpStatus.UNAUTHORIZED,
                "UNAUTHENTICATED", "Authentication required", "Inicia sesión para continuar.");
    }

    @Bean
    public AccessDeniedHandler apiAccessDeniedHandler() {
        return (request, response, exception) -> writeSecurityError(request, response, HttpStatus.FORBIDDEN,
                "FORBIDDEN", "Insufficient permissions", "Tu cuenta no tiene permiso para esta operación.");
    }

    @Override
    protected void configure(AuthenticationManagerBuilder auth) throws Exception {
        auth.userDetailsService(userService).passwordEncoder(passwordEncoder);
    }

    @Override
    protected void configure(HttpSecurity http) throws Exception {
        CookieCsrfTokenRepository csrfRepository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrfRepository.setHeaderName("X-XSRF-TOKEN");

        http
                .csrf()
                .csrfTokenRepository(csrfRepository)
                .ignoringAntMatchers("/api/auth/login", "/api/auth/logout")
                .and()
                .securityContext()
                .securityContextRepository(securityContextRepository())
                .and()
                .sessionManagement()
                .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
                .and()
                .authorizeRequests()
                .antMatchers("/actuator/health", "/actuator/health/**").permitAll()
                .antMatchers(METRICS_ENDPOINTS).access(publicMetrics ? "permitAll" : "hasRole('ADMIN')")
                .antMatchers("/actuator/**").hasRole("ADMIN")
                .antMatchers("/api/auth/csrf", "/api/auth/login", "/api/users/**").permitAll()
                // Demo login: the endpoints only exist when it is enabled (DemoLoginController); otherwise, 404.
                .antMatchers(HttpMethod.GET, "/api/auth/demo-accounts").permitAll()
                .antMatchers(HttpMethod.POST, "/api/auth/demo-login").permitAll()
                .antMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                .antMatchers(HttpMethod.GET, "/api/incidents", "/api/incidents/*",
                        "/api/incidents/map",
                        "/api/incidents/duplicates",
                        "/api/incidents/*/context",
                        "/api/incidents/*/status-changes",
                        "/api/incidents/*/attachments", "/api/incidents/*/attachments/*").permitAll()
                .antMatchers(HttpMethod.GET, "/api/opendata/incidents").permitAll()
                .antMatchers(HttpMethod.POST, "/api/incidents", "/api/reports/**").hasAnyRole("CITIZEN", "OPERATOR", "ADMIN")
                .antMatchers(HttpMethod.POST, "/api/incidents/*/attachments").hasAnyRole("CITIZEN", "OPERATOR", "ADMIN")
                .antMatchers(HttpMethod.PATCH, "/api/incidents/*").hasAnyRole("OPERATOR", "ADMIN")
                .antMatchers(HttpMethod.POST, "/api/incidents/*/assignments").hasAnyRole("OPERATOR", "ADMIN")
                .antMatchers(HttpMethod.GET, "/api/incidents/*/assignments").hasAnyRole("OPERATOR", "TECHNICIAN", "ADMIN")
                .antMatchers(HttpMethod.PATCH, "/api/incidents/*/assignments/*").hasAnyRole("OPERATOR","TECHNICIAN", "ADMIN")
                .antMatchers(HttpMethod.GET, "/api/incidents/*/reports").hasAnyRole("OPERATOR", "TECHNICIAN", "ADMIN")
                .antMatchers("/api/incidents/*/grouping-suggestions/**", "/api/incidents/*/merge",
                        "/api/incidents/*/split").hasAnyRole("OPERATOR", "ADMIN")
                .antMatchers("/api/technicians/**").hasAnyRole("OPERATOR", "ADMIN")
                .antMatchers("/api/analytics/**").hasAnyRole("OPERATOR", "ADMIN", "ANALYST")
                .antMatchers("/api/dashboard/**").hasAnyRole("OPERATOR", "TECHNICIAN", "ADMIN")
                .antMatchers("/api/admin/**").hasRole("ADMIN")
                .antMatchers(HttpMethod.POST, "/api/notifications").hasAnyRole(NOTIFICATION_WRITERS)
                .antMatchers(HttpMethod.PATCH, "/api/notifications/*/read").hasAnyRole(NOTIFICATION_WRITERS)
                .antMatchers("/api/**").authenticated()
                .anyRequest().permitAll()
                .and()
                .exceptionHandling()
                .authenticationEntryPoint(apiAuthenticationEntryPoint())
                .accessDeniedHandler(apiAccessDeniedHandler())
                .and()
                .logout()
                .logoutUrl("/api/auth/logout")
                .invalidateHttpSession(true)
                .clearAuthentication(true)
                .deleteCookies("JSESSIONID", "XSRF-TOKEN")
                .logoutSuccessHandler((request, response, authentication) -> response.setStatus(HttpServletResponse.SC_NO_CONTENT));
    }

    @Bean
    @Override
    public AuthenticationManager authenticationManagerBean() throws Exception {
        return super.authenticationManagerBean();
    }

    private void writeSecurityError(javax.servlet.http.HttpServletRequest request,
                                    HttpServletResponse response, HttpStatus status,
                                    String code, String title, String detail) throws IOException {
        // Same id as the response header set by RequestIdFilter (ADR-21).
        String requestId = RequestId.from(request);
        ApiError error = new ApiError();
        error.setType("https://api.urbanpulse.com/problems/" + code.toLowerCase());
        error.setTitle(title);
        error.setStatus(status.value());
        error.setCode(code);
        error.setDetail(detail);
        error.setInstance(request.getRequestURI());
        error.setRequestId(requestId);
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader(RequestId.HEADER, requestId);
        objectMapper.writeValue(response.getOutputStream(), error);
    }
}

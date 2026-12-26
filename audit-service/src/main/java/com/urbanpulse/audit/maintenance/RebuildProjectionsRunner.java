package com.urbanpulse.audit.maintenance;

import com.urbanpulse.audit.service.IncidentStatusProjectionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

// One-off maintenance task: rebuilds the projections from audit_events and exits (ADR-36).
// It does not need RabbitMQ and can run while the service is up:
//   java -jar audit-service.jar --spring.profiles.active=rebuild-projections
// If the rebuild fails, the exception stops the application with a non-zero exit code.
@Component
@Profile("rebuild-projections")
public class RebuildProjectionsRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(RebuildProjectionsRunner.class);

    private final IncidentStatusProjectionService projectionService;
    private final ApplicationContext applicationContext;

    public RebuildProjectionsRunner(IncidentStatusProjectionService projectionService,
                                    ApplicationContext applicationContext) {
        this.projectionService = projectionService;
        this.applicationContext = applicationContext;
    }

    @Override
    public void run(String... args) {
        log.info("Rebuilding incident_status_history from audit_events");
        int incidents = projectionService.rebuildAll();
        log.info("incident_status_history rebuilt: {} incidents processed", incidents);

        System.exit(SpringApplication.exit(applicationContext));
    }
}

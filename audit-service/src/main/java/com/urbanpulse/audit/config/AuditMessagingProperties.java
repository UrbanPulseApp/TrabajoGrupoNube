package com.urbanpulse.audit.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

// Names of the RabbitMQ exchanges and queues used by the audit service (ADR-35).
// The topic exchanges are shared with the monolith: both services must use the same names.
@ConfigurationProperties(prefix = "audit.messaging")
public class AuditMessagingProperties {

    private String incidentExchange = "urbanpulse.incident-events";
    private String userExchange = "urbanpulse.user-events";
    private String deadLetterExchange = "audit.dlx";

    private String incidentQueue = "audit.incident-events";
    private String userQueue = "audit.user-events";

    private String incidentDeadLetterQueue = "audit.incident-events.dlq";
    private String userDeadLetterQueue = "audit.user-events.dlq";

    public String getIncidentExchange() {
        return incidentExchange;
    }

    public void setIncidentExchange(String incidentExchange) {
        this.incidentExchange = incidentExchange;
    }

    public String getUserExchange() {
        return userExchange;
    }

    public void setUserExchange(String userExchange) {
        this.userExchange = userExchange;
    }

    public String getDeadLetterExchange() {
        return deadLetterExchange;
    }

    public void setDeadLetterExchange(String deadLetterExchange) {
        this.deadLetterExchange = deadLetterExchange;
    }

    public String getIncidentQueue() {
        return incidentQueue;
    }

    public void setIncidentQueue(String incidentQueue) {
        this.incidentQueue = incidentQueue;
    }

    public String getUserQueue() {
        return userQueue;
    }

    public void setUserQueue(String userQueue) {
        this.userQueue = userQueue;
    }

    public String getIncidentDeadLetterQueue() {
        return incidentDeadLetterQueue;
    }

    public void setIncidentDeadLetterQueue(String incidentDeadLetterQueue) {
        this.incidentDeadLetterQueue = incidentDeadLetterQueue;
    }

    public String getUserDeadLetterQueue() {
        return userDeadLetterQueue;
    }

    public void setUserDeadLetterQueue(String userDeadLetterQueue) {
        this.userDeadLetterQueue = userDeadLetterQueue;
    }
}

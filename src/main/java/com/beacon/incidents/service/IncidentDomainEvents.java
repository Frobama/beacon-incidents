package com.beacon.incidents.service;

import com.beacon.incidents.domain.RunbookRisk;
import com.beacon.incidents.domain.Severity;
import java.time.Instant;
import java.util.Map;

public final class IncidentDomainEvents {

    private IncidentDomainEvents() {
    }

    public record Opened(String eventId, Instant occurredAt, String incidentId, String title,
                         String service, Severity severity) {
    }

    public record Acknowledged(String eventId, Instant occurredAt, String incidentId, String acknowledgedBy) {
    }

    public record Resolved(String eventId, Instant occurredAt, String incidentId, String resolvedBy) {
    }

    public record AlertAttached(String eventId, Instant occurredAt, String incidentId, String alertId) {
    }

    public record SeverityChanged(String eventId, Instant occurredAt, String incidentId, Severity previous,
                                  Severity current, String changedBy) {
    }

    public record RunbookRequested(String eventId, Instant occurredAt, String executionId, String incidentId,
                                   String runbookId, RunbookRisk risk, String requestedBy,
                                   Map<String, String> params) {
    }

    public record RunbookApproved(String eventId, Instant occurredAt, String executionId, String incidentId,
                                  String approvedBy) {
    }

    public record RunbookRejected(String eventId, Instant occurredAt, String executionId, String incidentId,
                                  String rejectedBy, String reason) {
    }

    public record RunbookExecuted(String eventId, Instant occurredAt, String executionId, String incidentId,
                                  String runbookId, boolean success, String resultSummary) {
    }
}

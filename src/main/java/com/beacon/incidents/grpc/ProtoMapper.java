package com.beacon.incidents.grpc;

import com.beacon.incidents.domain.EntryKind;
import com.beacon.incidents.domain.Incident;
import com.beacon.incidents.domain.IncidentStatus;
import com.beacon.incidents.domain.Postmortem;
import com.beacon.incidents.domain.PostmortemOrigin;
import com.beacon.incidents.domain.PostmortemStatus;
import com.beacon.incidents.domain.Severity;
import com.beacon.incidents.domain.TimelineEntry;
import com.google.protobuf.Timestamp;
import com.beacon.incidents.v1.TimelineEntryKind;
import java.time.Instant;
import java.util.List;

/** Traduce entre el dominio y los mensajes Protobuf de beacon-contracts. */
public final class ProtoMapper {

    private ProtoMapper() {
    }

    // ---------- Severity ----------

    public static Severity severityOrNull(com.beacon.common.v1.Severity value) {
        return switch (value) {
            case SEVERITY_LOW -> Severity.LOW;
            case SEVERITY_MEDIUM -> Severity.MEDIUM;
            case SEVERITY_HIGH -> Severity.HIGH;
            case SEVERITY_CRITICAL -> Severity.CRITICAL;
            default -> null; // UNSPECIFIED o UNRECOGNIZED
        };
    }

    public static Severity severityRequired(com.beacon.common.v1.Severity value) {
        Severity severity = severityOrNull(value);
        if (severity == null) {
            throw new IllegalArgumentException("severity is required");
        }
        return severity;
    }

    public static com.beacon.common.v1.Severity severityToProto(Severity value) {
        return switch (value) {
            case LOW -> com.beacon.common.v1.Severity.SEVERITY_LOW;
            case MEDIUM -> com.beacon.common.v1.Severity.SEVERITY_MEDIUM;
            case HIGH -> com.beacon.common.v1.Severity.SEVERITY_HIGH;
            case CRITICAL -> com.beacon.common.v1.Severity.SEVERITY_CRITICAL;
        };
    }

    // ---------- IncidentStatus ----------

    public static IncidentStatus statusOrNull(com.beacon.common.v1.IncidentStatus value) {
        return switch (value) {
            case INCIDENT_STATUS_TRIGGERED -> IncidentStatus.TRIGGERED;
            case INCIDENT_STATUS_ACKNOWLEDGED -> IncidentStatus.ACKNOWLEDGED;
            case INCIDENT_STATUS_MITIGATING -> IncidentStatus.MITIGATING;
            case INCIDENT_STATUS_RESOLVED -> IncidentStatus.RESOLVED;
            case INCIDENT_STATUS_POSTMORTEM -> IncidentStatus.POSTMORTEM;
            default -> null; // UNSPECIFIED o UNRECOGNIZED
        };
    }

    public static IncidentStatus statusRequired(com.beacon.common.v1.IncidentStatus value) {
        IncidentStatus status = statusOrNull(value);
        if (status == null) {
            throw new IllegalArgumentException("status is required");
        }
        return status;
    }

    public static com.beacon.common.v1.IncidentStatus statusToProto(IncidentStatus value) {
        return switch (value) {
            case TRIGGERED -> com.beacon.common.v1.IncidentStatus.INCIDENT_STATUS_TRIGGERED;
            case ACKNOWLEDGED -> com.beacon.common.v1.IncidentStatus.INCIDENT_STATUS_ACKNOWLEDGED;
            case MITIGATING -> com.beacon.common.v1.IncidentStatus.INCIDENT_STATUS_MITIGATING;
            case RESOLVED -> com.beacon.common.v1.IncidentStatus.INCIDENT_STATUS_RESOLVED;
            case POSTMORTEM -> com.beacon.common.v1.IncidentStatus.INCIDENT_STATUS_POSTMORTEM;
        };
    }

    // ---------- TimelineEntryKind ----------

    public static EntryKind kindRequired(TimelineEntryKind value) {
        return switch (value) {
            case TIMELINE_ENTRY_KIND_STATUS_CHANGED -> EntryKind.STATUS_CHANGED;
            case TIMELINE_ENTRY_KIND_ALERT_ATTACHED -> EntryKind.ALERT_ATTACHED;
            case TIMELINE_ENTRY_KIND_NOTIFICATION_SENT -> EntryKind.NOTIFICATION_SENT;
            case TIMELINE_ENTRY_KIND_ESCALATED -> EntryKind.ESCALATED;
            case TIMELINE_ENTRY_KIND_RUNBOOK_EXECUTED -> EntryKind.RUNBOOK_EXECUTED;
            case TIMELINE_ENTRY_KIND_MCP_ANALYSIS -> EntryKind.MCP_ANALYSIS;
            case TIMELINE_ENTRY_KIND_NOTE -> EntryKind.NOTE;
            default -> throw new IllegalArgumentException("kind is required");
        };
    }

    public static TimelineEntryKind kindToProto(EntryKind value) {
        return switch (value) {
            case STATUS_CHANGED -> TimelineEntryKind.TIMELINE_ENTRY_KIND_STATUS_CHANGED;
            case ALERT_ATTACHED -> TimelineEntryKind.TIMELINE_ENTRY_KIND_ALERT_ATTACHED;
            case NOTIFICATION_SENT -> TimelineEntryKind.TIMELINE_ENTRY_KIND_NOTIFICATION_SENT;
            case ESCALATED -> TimelineEntryKind.TIMELINE_ENTRY_KIND_ESCALATED;
            case RUNBOOK_EXECUTED -> TimelineEntryKind.TIMELINE_ENTRY_KIND_RUNBOOK_EXECUTED;
            case MCP_ANALYSIS -> TimelineEntryKind.TIMELINE_ENTRY_KIND_MCP_ANALYSIS;
            case NOTE -> TimelineEntryKind.TIMELINE_ENTRY_KIND_NOTE;
        };
    }

    // ---------- Postmortem ----------

    public static PostmortemStatus postmortemStatusOrNull(
            com.beacon.incidents.v1.PostmortemStatus value) {
        return switch (value) {
            case POSTMORTEM_STATUS_DRAFT -> PostmortemStatus.DRAFT;
            case POSTMORTEM_STATUS_PUBLISHED -> PostmortemStatus.PUBLISHED;
            default -> null;
        };
    }

    public static com.beacon.incidents.v1.PostmortemStatus postmortemStatusToProto(PostmortemStatus value) {
        return switch (value) {
            case DRAFT -> com.beacon.incidents.v1.PostmortemStatus.POSTMORTEM_STATUS_DRAFT;
            case PUBLISHED -> com.beacon.incidents.v1.PostmortemStatus.POSTMORTEM_STATUS_PUBLISHED;
        };
    }

    public static PostmortemOrigin postmortemOriginRequired(
            com.beacon.incidents.v1.PostmortemOrigin value) {
        return switch (value) {
            case POSTMORTEM_ORIGIN_MCP -> PostmortemOrigin.MCP;
            case POSTMORTEM_ORIGIN_HUMAN -> PostmortemOrigin.HUMAN;
            default -> throw new IllegalArgumentException("origin is required");
        };
    }

    public static com.beacon.incidents.v1.PostmortemOrigin postmortemOriginToProto(
            PostmortemOrigin value) {
        return switch (value) {
            case MCP -> com.beacon.incidents.v1.PostmortemOrigin.POSTMORTEM_ORIGIN_MCP;
            case HUMAN -> com.beacon.incidents.v1.PostmortemOrigin.POSTMORTEM_ORIGIN_HUMAN;
        };
    }

    public static com.beacon.incidents.v1.Postmortem postmortemToProto(Postmortem postmortem) {
        com.beacon.incidents.v1.Postmortem.Builder builder =
                com.beacon.incidents.v1.Postmortem.newBuilder()
                        .setIncidentId(postmortem.getIncidentId().toString())
                        .setContentMarkdown(postmortem.getContentMarkdown())
                        .setStatus(postmortemStatusToProto(postmortem.getStatus()))
                        .setOrigin(postmortemOriginToProto(postmortem.getOrigin()))
                        .setCreatedAt(toTimestamp(postmortem.getCreatedAt()))
                        .setUpdatedAt(toTimestamp(postmortem.getUpdatedAt()))
                        .setUpdatedBy(postmortem.getUpdatedBy());
        if (postmortem.getPublishedAt() != null) {
            builder.setPublishedAt(toTimestamp(postmortem.getPublishedAt()));
        }
        return builder.build();
    }

    // ---------- Mensajes ----------

    public static com.beacon.incidents.v1.TimelineEntry entryToProto(TimelineEntry entry) {
        return com.beacon.incidents.v1.TimelineEntry.newBuilder()
                .setId(entry.getId().toString())
                .setKind(kindToProto(entry.getKind()))
                .setMessage(entry.getMessage())
                .setActor(entry.getActor())
                .setCreatedAt(toTimestamp(entry.getCreatedAt()))
                .build();
    }

    public static com.beacon.incidents.v1.Incident incidentToProto(Incident incident, List<TimelineEntry> entries) {
        com.beacon.incidents.v1.Incident.Builder builder = com.beacon.incidents.v1.Incident.newBuilder()
                .setId(incident.getId().toString())
                .setTitle(incident.getTitle())
                .setService(incident.getService())
                .setStatus(statusToProto(incident.getStatus()))
                .setSeverity(severityToProto(incident.getSeverity()))
                .addAllAlertIds(incident.getAlertIds())
                .setCreatedAt(toTimestamp(incident.getCreatedAt()))
                .setUpdatedAt(toTimestamp(incident.getUpdatedAt()));
        if (incident.getAssigneeId() != null) {
            builder.setAssigneeId(incident.getAssigneeId());
        }
        if (incident.getResolvedAt() != null) {
            builder.setResolvedAt(toTimestamp(incident.getResolvedAt()));
        }
        entries.forEach(entry -> builder.addTimeline(entryToProto(entry)));
        return builder.build();
    }

    // ---------- RunbookExecution (Fase 5B) ----------

    public static com.beacon.incidents.domain.RunbookRisk runbookRiskOrNull(
            com.beacon.incidents.v1.RunbookRisk value) {
        return switch (value) {
            case RUNBOOK_RISK_LOW -> com.beacon.incidents.domain.RunbookRisk.LOW;
            case RUNBOOK_RISK_MEDIUM -> com.beacon.incidents.domain.RunbookRisk.MEDIUM;
            case RUNBOOK_RISK_HIGH -> com.beacon.incidents.domain.RunbookRisk.HIGH;
            default -> null;
        };
    }

    public static com.beacon.incidents.domain.RunbookRisk runbookRiskRequired(
            com.beacon.incidents.v1.RunbookRisk value) {
        com.beacon.incidents.domain.RunbookRisk risk = runbookRiskOrNull(value);
        if (risk == null) {
            throw new IllegalArgumentException("risk is required");
        }
        return risk;
    }

    public static com.beacon.incidents.v1.RunbookRisk runbookRiskToProto(
            com.beacon.incidents.domain.RunbookRisk value) {
        return switch (value) {
            case LOW -> com.beacon.incidents.v1.RunbookRisk.RUNBOOK_RISK_LOW;
            case MEDIUM -> com.beacon.incidents.v1.RunbookRisk.RUNBOOK_RISK_MEDIUM;
            case HIGH -> com.beacon.incidents.v1.RunbookRisk.RUNBOOK_RISK_HIGH;
        };
    }

    public static com.beacon.incidents.domain.RunbookExecutionStatus runbookStatusOrNull(
            com.beacon.incidents.v1.RunbookExecutionStatus value) {
        return switch (value) {
            case RUNBOOK_EXECUTION_STATUS_PENDING_APPROVAL ->
                    com.beacon.incidents.domain.RunbookExecutionStatus.PENDING_APPROVAL;
            case RUNBOOK_EXECUTION_STATUS_APPROVED ->
                    com.beacon.incidents.domain.RunbookExecutionStatus.APPROVED;
            case RUNBOOK_EXECUTION_STATUS_RUNNING ->
                    com.beacon.incidents.domain.RunbookExecutionStatus.RUNNING;
            case RUNBOOK_EXECUTION_STATUS_SUCCEEDED ->
                    com.beacon.incidents.domain.RunbookExecutionStatus.SUCCEEDED;
            case RUNBOOK_EXECUTION_STATUS_FAILED ->
                    com.beacon.incidents.domain.RunbookExecutionStatus.FAILED;
            case RUNBOOK_EXECUTION_STATUS_REJECTED ->
                    com.beacon.incidents.domain.RunbookExecutionStatus.REJECTED;
            case RUNBOOK_EXECUTION_STATUS_EXPIRED ->
                    com.beacon.incidents.domain.RunbookExecutionStatus.EXPIRED;
            default -> null;
        };
    }

    public static com.beacon.incidents.v1.RunbookExecutionStatus runbookStatusToProto(
            com.beacon.incidents.domain.RunbookExecutionStatus value) {
        return switch (value) {
            case PENDING_APPROVAL ->
                    com.beacon.incidents.v1.RunbookExecutionStatus.RUNBOOK_EXECUTION_STATUS_PENDING_APPROVAL;
            case APPROVED ->
                    com.beacon.incidents.v1.RunbookExecutionStatus.RUNBOOK_EXECUTION_STATUS_APPROVED;
            case RUNNING ->
                    com.beacon.incidents.v1.RunbookExecutionStatus.RUNBOOK_EXECUTION_STATUS_RUNNING;
            case SUCCEEDED ->
                    com.beacon.incidents.v1.RunbookExecutionStatus.RUNBOOK_EXECUTION_STATUS_SUCCEEDED;
            case FAILED ->
                    com.beacon.incidents.v1.RunbookExecutionStatus.RUNBOOK_EXECUTION_STATUS_FAILED;
            case REJECTED ->
                    com.beacon.incidents.v1.RunbookExecutionStatus.RUNBOOK_EXECUTION_STATUS_REJECTED;
            case EXPIRED ->
                    com.beacon.incidents.v1.RunbookExecutionStatus.RUNBOOK_EXECUTION_STATUS_EXPIRED;
        };
    }

    public static com.beacon.incidents.v1.RunbookExecution runbookExecutionToProto(
            com.beacon.incidents.domain.RunbookExecution execution) {
        com.beacon.incidents.v1.RunbookExecution.Builder builder =
                com.beacon.incidents.v1.RunbookExecution.newBuilder()
                        .setId(execution.getId().toString())
                        .setIncidentId(execution.getIncidentId().toString())
                        .setRunbookId(execution.getRunbookId())
                        .putAllParams(execution.getParams())
                        .setRisk(runbookRiskToProto(execution.getRisk()))
                        .setStatus(runbookStatusToProto(execution.getStatus()))
                        .setRequestedBy(execution.getRequestedBy())
                        .setRequestedAt(toTimestamp(execution.getRequestedAt()));
        if (execution.getApprovedBy() != null) {
            builder.setApprovedBy(execution.getApprovedBy());
        }
        if (execution.getReason() != null) {
            builder.setReason(execution.getReason());
        }
        if (execution.getResultSummary() != null) {
            builder.setResultSummary(execution.getResultSummary());
        }
        if (execution.getApprovedAt() != null) {
            builder.setApprovedAt(toTimestamp(execution.getApprovedAt()));
        }
        if (execution.getStartedAt() != null) {
            builder.setStartedAt(toTimestamp(execution.getStartedAt()));
        }
        if (execution.getFinishedAt() != null) {
            builder.setFinishedAt(toTimestamp(execution.getFinishedAt()));
        }
        return builder.build();
    }

    public static Timestamp toTimestamp(Instant instant) {
        return Timestamp.newBuilder()
                .setSeconds(instant.getEpochSecond())
                .setNanos(instant.getNano())
                .build();
    }

    public static Instant toInstant(Timestamp timestamp) {
        return Instant.ofEpochSecond(timestamp.getSeconds(), timestamp.getNanos());
    }
}

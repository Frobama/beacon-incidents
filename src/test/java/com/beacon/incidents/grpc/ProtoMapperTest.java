package com.beacon.incidents.grpc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.beacon.incidents.domain.EntryKind;
import com.beacon.incidents.domain.Incident;
import com.beacon.incidents.domain.IncidentStatus;
import com.beacon.incidents.domain.Postmortem;
import com.beacon.incidents.domain.PostmortemOrigin;
import com.beacon.incidents.domain.PostmortemStatus;
import com.beacon.incidents.domain.RunbookExecution;
import com.beacon.incidents.domain.RunbookExecutionStatus;
import com.beacon.incidents.domain.RunbookRisk;
import com.beacon.incidents.domain.Severity;
import com.beacon.incidents.domain.TimelineEntry;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ProtoMapperTest {

    @Test
    void mapsIncidentToProto() {
        Incident incident = Incident.open("DB down", "checkout", Severity.HIGH);
        TimelineEntry entry = TimelineEntry.of(incident.getId(), EntryKind.NOTE, "hola", "ana");

        com.beacon.incidents.v1.Incident proto = ProtoMapper.incidentToProto(incident, List.of(entry));

        assertEquals(incident.getId().toString(), proto.getId());
        assertEquals("DB down", proto.getTitle());
        assertEquals(com.beacon.common.v1.IncidentStatus.INCIDENT_STATUS_TRIGGERED, proto.getStatus());
        assertEquals(com.beacon.common.v1.Severity.SEVERITY_HIGH, proto.getSeverity());
        assertEquals(1, proto.getTimelineCount());
        assertTrue(proto.getAssigneeId().isEmpty());
        assertTrue(!proto.hasResolvedAt());
    }

    @Test
    void convertsInstantToTimestamp() {
        Instant instant = Instant.ofEpochSecond(1_700_000_000L, 123_000_000);

        var timestamp = ProtoMapper.toTimestamp(instant);

        assertEquals(1_700_000_000L, timestamp.getSeconds());
        assertEquals(123_000_000, timestamp.getNanos());
    }

    @Test
    void unspecifiedFiltersMapToNull() {
        assertNull(ProtoMapper.severityOrNull(com.beacon.common.v1.Severity.SEVERITY_UNSPECIFIED));
        assertNull(ProtoMapper.statusOrNull(com.beacon.common.v1.IncidentStatus.INCIDENT_STATUS_UNSPECIFIED));
    }

    @Test
    void requiredEnumsRejectUnspecified() {
        assertThrows(IllegalArgumentException.class,
                () -> ProtoMapper.severityRequired(com.beacon.common.v1.Severity.SEVERITY_UNSPECIFIED));
        assertThrows(IllegalArgumentException.class,
                () -> ProtoMapper.statusRequired(com.beacon.common.v1.IncidentStatus.INCIDENT_STATUS_UNSPECIFIED));
    }

    @Test
    void enumsRoundTrip() {
        for (Severity severity : Severity.values()) {
            assertEquals(severity, ProtoMapper.severityRequired(ProtoMapper.severityToProto(severity)));
        }
        for (IncidentStatus status : IncidentStatus.values()) {
            assertEquals(status, ProtoMapper.statusRequired(ProtoMapper.statusToProto(status)));
        }
        for (EntryKind kind : EntryKind.values()) {
            assertEquals(kind, ProtoMapper.kindRequired(ProtoMapper.kindToProto(kind)));
        }
    }

    @Test
    void mapsPostmortemToProto() {
        Incident incident = Incident.open("DB down", "checkout", Severity.HIGH);
        Postmortem postmortem = Postmortem.draft(
                incident.getId(), "# Summary", PostmortemOrigin.MCP, "mcp");

        com.beacon.incidents.v1.Postmortem proto =
                ProtoMapper.postmortemToProto(postmortem);

        assertEquals(incident.getId().toString(), proto.getIncidentId());
        assertEquals("# Summary", proto.getContentMarkdown());
        assertEquals(com.beacon.incidents.v1.PostmortemStatus.POSTMORTEM_STATUS_DRAFT,
                proto.getStatus());
        assertEquals(com.beacon.incidents.v1.PostmortemOrigin.POSTMORTEM_ORIGIN_MCP,
                proto.getOrigin());
        assertEquals("mcp", proto.getUpdatedBy());
    }

    @Test
    void runbookEnumsRoundTrip() {
        for (RunbookRisk risk : RunbookRisk.values()) {
            assertEquals(risk, ProtoMapper.runbookRiskRequired(ProtoMapper.runbookRiskToProto(risk)));
        }
        for (RunbookExecutionStatus status : RunbookExecutionStatus.values()) {
            assertEquals(status, ProtoMapper.runbookStatusOrNull(ProtoMapper.runbookStatusToProto(status)));
        }
        assertNull(ProtoMapper.runbookRiskOrNull(com.beacon.incidents.v1.RunbookRisk.RUNBOOK_RISK_UNSPECIFIED));
        assertNull(ProtoMapper.runbookStatusOrNull(
                com.beacon.incidents.v1.RunbookExecutionStatus.RUNBOOK_EXECUTION_STATUS_UNSPECIFIED));
        assertThrows(IllegalArgumentException.class, () -> ProtoMapper.runbookRiskRequired(
                com.beacon.incidents.v1.RunbookRisk.RUNBOOK_RISK_UNSPECIFIED));
    }

    @Test
    void mapsRunbookExecutionToProtoWithTimestamps() {
        UUID incidentId = UUID.randomUUID();
        RunbookExecution execution = RunbookExecution.request(incidentId, "restart_deployment",
                Map.of("namespace", "demo-apps", "deployment", "demo-api"),
                RunbookRisk.MEDIUM, "ana");
        execution.approve("bea", true);
        execution.start();
        execution.complete(true, "rollout complete");

        com.beacon.incidents.v1.RunbookExecution proto =
                ProtoMapper.runbookExecutionToProto(execution);

        assertEquals(execution.getId().toString(), proto.getId());
        assertEquals(incidentId.toString(), proto.getIncidentId());
        assertEquals("restart_deployment", proto.getRunbookId());
        assertEquals("demo-apps", proto.getParamsMap().get("namespace"));
        assertEquals(com.beacon.incidents.v1.RunbookRisk.RUNBOOK_RISK_MEDIUM, proto.getRisk());
        assertEquals(com.beacon.incidents.v1.RunbookExecutionStatus.RUNBOOK_EXECUTION_STATUS_SUCCEEDED,
                proto.getStatus());
        assertEquals("ana", proto.getRequestedBy());
        assertEquals("bea", proto.getApprovedBy());
        assertEquals("rollout complete", proto.getResultSummary());
        assertTrue(proto.hasRequestedAt());
        assertTrue(proto.hasApprovedAt());
        assertTrue(proto.hasStartedAt());
        assertTrue(proto.hasFinishedAt());
    }
}

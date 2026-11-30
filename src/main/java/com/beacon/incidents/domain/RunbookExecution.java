package com.beacon.incidents.domain;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Ejecución de un runbook del catálogo cerrado. Incidentes es la fuente de
 * verdad del estado; el orquestador (backend) solicita, aprueba y completa, y el
 * MCP es el único que actúa sobre el cluster.
 */
@Entity
@Table(name = "runbook_executions")
public class RunbookExecution {

    @Id
    private UUID id;

    @Version
    private Long version;

    @Column(name = "incident_id", nullable = false)
    private UUID incidentId;

    @Column(name = "runbook_id", nullable = false, length = 64)
    private String runbookId;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "runbook_execution_params", joinColumns = @JoinColumn(name = "execution_id"))
    @MapKeyColumn(name = "param_key", length = 100)
    @Column(name = "param_value", nullable = false, length = 500)
    private Map<String, String> params = new LinkedHashMap<>();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RunbookRisk risk;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private RunbookExecutionStatus status;

    @Column(name = "requested_by", nullable = false, length = 100)
    private String requestedBy;

    @Column(name = "approved_by", length = 100)
    private String approvedBy;

    @Column(name = "rejected_by", length = 100)
    private String rejectedBy;

    @Column(length = 1000)
    private String reason;

    @Column(name = "result_summary", length = 2000)
    private String resultSummary;

    /** Clave del workload (namespace/deployment) para la regla de ejecución única. */
    @Column(name = "workload_key", nullable = false, length = 255)
    private String workloadKey;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    @Column(name = "approved_at")
    private Instant approvedAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected RunbookExecution() {
        // requerido por JPA
    }

    public static RunbookExecution request(UUID incidentId, String runbookId, Map<String, String> params,
                                           RunbookRisk risk, String requestedBy) {
        RunbookExecution execution = new RunbookExecution();
        Instant now = now();
        execution.id = UUID.randomUUID();
        execution.incidentId = incidentId;
        execution.runbookId = runbookId;
        execution.params = new LinkedHashMap<>(params);
        execution.risk = risk;
        execution.status = RunbookExecutionStatus.PENDING_APPROVAL;
        execution.requestedBy = requestedBy;
        execution.workloadKey = workloadKey(params);
        execution.requestedAt = now;
        execution.updatedAt = now;
        return execution;
    }

    public void approve(String approvedBy, boolean fourEyesEnabled) {
        RunbookExecutionTransitions.validate(status, RunbookExecutionStatus.APPROVED);
        if (fourEyesEnabled && this.requestedBy.equals(approvedBy)) {
            throw new InvalidRunbookTransitionException(
                    "the requester cannot approve their own runbook execution");
        }
        Instant now = now();
        this.status = RunbookExecutionStatus.APPROVED;
        this.approvedBy = approvedBy;
        this.approvedAt = now;
        this.updatedAt = now;
    }

    public void reject(String rejectedBy, String reason) {
        RunbookExecutionTransitions.validate(status, RunbookExecutionStatus.REJECTED);
        Instant now = now();
        this.status = RunbookExecutionStatus.REJECTED;
        this.rejectedBy = rejectedBy;
        this.reason = reason;
        this.finishedAt = now;
        this.updatedAt = now;
    }

    public void start() {
        RunbookExecutionTransitions.validate(status, RunbookExecutionStatus.RUNNING);
        Instant now = now();
        this.status = RunbookExecutionStatus.RUNNING;
        this.startedAt = now;
        this.updatedAt = now;
    }

    public void complete(boolean success, String resultSummary) {
        RunbookExecutionStatus target =
                success ? RunbookExecutionStatus.SUCCEEDED : RunbookExecutionStatus.FAILED;
        RunbookExecutionTransitions.validate(status, target);
        Instant now = now();
        this.status = target;
        this.resultSummary = resultSummary;
        this.finishedAt = now;
        this.updatedAt = now;
    }

    public void expire() {
        RunbookExecutionTransitions.validate(status, RunbookExecutionStatus.EXPIRED);
        Instant now = now();
        this.status = RunbookExecutionStatus.EXPIRED;
        this.finishedAt = now;
        this.updatedAt = now;
    }

    public boolean isExpired(Instant now, Duration approvalTtl) {
        return status == RunbookExecutionStatus.PENDING_APPROVAL
                && requestedAt.plus(approvalTtl).isBefore(now);
    }

    public static String workloadKey(Map<String, String> params) {
        String namespace = params.getOrDefault("namespace", "");
        String deployment = params.getOrDefault("deployment", "");
        return namespace + "/" + deployment;
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public UUID getId() {
        return id;
    }

    public UUID getIncidentId() {
        return incidentId;
    }

    public String getRunbookId() {
        return runbookId;
    }

    public Map<String, String> getParams() {
        return params;
    }

    public RunbookRisk getRisk() {
        return risk;
    }

    public RunbookExecutionStatus getStatus() {
        return status;
    }

    public String getRequestedBy() {
        return requestedBy;
    }

    public String getApprovedBy() {
        return approvedBy;
    }

    public String getRejectedBy() {
        return rejectedBy;
    }

    public String getReason() {
        return reason;
    }

    public String getResultSummary() {
        return resultSummary;
    }

    public String getWorkloadKey() {
        return workloadKey;
    }

    public Instant getRequestedAt() {
        return requestedAt;
    }

    public Instant getApprovedAt() {
        return approvedAt;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}

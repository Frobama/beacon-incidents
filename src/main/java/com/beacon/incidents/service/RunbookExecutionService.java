package com.beacon.incidents.service;

import com.beacon.incidents.domain.EntryKind;
import com.beacon.incidents.domain.IncidentNotFoundException;
import com.beacon.incidents.domain.InvalidRunbookTransitionException;
import com.beacon.incidents.domain.RunbookExecution;
import com.beacon.incidents.domain.RunbookExecutionNotFoundException;
import com.beacon.incidents.domain.RunbookExecutionStatus;
import com.beacon.incidents.domain.RunbookRisk;
import com.beacon.incidents.domain.TimelineEntry;
import com.beacon.incidents.repository.IncidentRepository;
import com.beacon.incidents.repository.RunbookExecutionRepository;
import com.beacon.incidents.repository.TimelineEntryRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fuente de verdad del ciclo de vida de las ejecuciones de runbooks. Aplica las
 * reglas de aprobación (cuatro ojos, expiración, una ejecución activa por
 * workload) y deja constancia en el timeline del incidente.
 */
@Service
public class RunbookExecutionService {

    static final int DEFAULT_PAGE_SIZE = 20;
    static final int MAX_PAGE_SIZE = 100;
    private static final String SYSTEM_ACTOR = "system";
    private static final int RUNBOOK_LOCK_NAMESPACE = 0x1BEB;
    private static final List<RunbookExecutionStatus> ACTIVE_STATUSES =
            List.of(RunbookExecutionStatus.PENDING_APPROVAL,
                    RunbookExecutionStatus.APPROVED,
                    RunbookExecutionStatus.RUNNING);

    private final RunbookExecutionRepository executions;
    private final IncidentRepository incidents;
    private final TimelineEntryRepository timeline;
    private final ApplicationEventPublisher publisher;
    private final boolean fourEyesEnabled;
    private final Duration approvalTtl;

    public RunbookExecutionService(RunbookExecutionRepository executions, IncidentRepository incidents,
                                   TimelineEntryRepository timeline, ApplicationEventPublisher publisher,
                                   @Value("${beacon.runbooks.four-eyes-enabled:true}") boolean fourEyesEnabled,
                                   @Value("${beacon.runbooks.approval-ttl:PT30M}") Duration approvalTtl) {
        this.executions = executions;
        this.incidents = incidents;
        this.timeline = timeline;
        this.publisher = publisher;
        this.fourEyesEnabled = fourEyesEnabled;
        this.approvalTtl = approvalTtl;
    }

    @Transactional
    public RunbookExecution create(UUID incidentId, String runbookId, Map<String, String> params,
                                   RunbookRisk risk, String requestedBy) {
        if (incidents.findById(incidentId).isEmpty()) {
            throw new IncidentNotFoundException(incidentId);
        }
        requireText(runbookId, "runbook_id");
        requireText(requestedBy, "requested_by");
        if (params == null) {
            throw new IllegalArgumentException("params is required");
        }
        if (risk == null) {
            throw new IllegalArgumentException("risk is required");
        }
        String namespace = params.get("namespace");
        String deployment = params.get("deployment");
        requireText(namespace, "namespace");
        requireText(deployment, "deployment");
        String workloadKey = namespace.trim() + "/" + deployment.trim();

        // Serializa las solicitudes del mismo workload para que la regla de
        // "una ejecución activa" no se pueda saltar con dos llamadas concurrentes.
        executions.acquireTransactionLock(RUNBOOK_LOCK_NAMESPACE, workloadKey);
        if (executions.existsByWorkloadKeyAndStatusIn(workloadKey, ACTIVE_STATUSES)) {
            throw new InvalidRunbookTransitionException(
                    "a runbook execution is already active for workload " + workloadKey);
        }

        String who = requestedBy.trim();
        RunbookExecution execution = executions.save(
                RunbookExecution.request(incidentId, runbookId.trim(), params, risk, who));
        addEntry(incidentId, "Runbook " + execution.getRunbookId() + " solicitado (riesgo " + risk + ")", who);
        publisher.publishEvent(new IncidentDomainEvents.RunbookRequested(
                UUID.randomUUID().toString(), Instant.now(), execution.getId().toString(),
                incidentId.toString(), execution.getRunbookId(), risk, who, execution.getParams()));
        return execution;
    }

    @Transactional(readOnly = true)
    public RunbookExecution get(UUID id) {
        return find(id);
    }

    @Transactional(readOnly = true)
    public RunbookExecutionPage list(UUID incidentId, RunbookExecutionStatus status,
                                     int pageSize, int pageIndex) {
        int size = pageSize <= 0 ? DEFAULT_PAGE_SIZE : Math.min(pageSize, MAX_PAGE_SIZE);
        PageRequest pageRequest = PageRequest.of(pageIndex, size, Sort.by(Sort.Direction.DESC, "requestedAt"));
        Page<RunbookExecution> page;
        if (incidentId != null && status != null) {
            page = executions.findByIncidentIdAndStatus(incidentId, status, pageRequest);
        } else if (incidentId != null) {
            page = executions.findByIncidentId(incidentId, pageRequest);
        } else if (status != null) {
            page = executions.findByStatus(status, pageRequest);
        } else {
            page = executions.findAll(pageRequest);
        }
        return new RunbookExecutionPage(page.getContent(), page.hasNext());
    }

    @Transactional
    public RunbookExecution approve(UUID id, String approvedBy) {
        requireText(approvedBy, "approved_by");
        RunbookExecution execution = find(id);
        if (execution.isExpired(Instant.now(), approvalTtl)) {
            throw new InvalidRunbookTransitionException("the runbook execution has expired");
        }
        String who = approvedBy.trim();
        execution.approve(who, fourEyesEnabled);
        executions.save(execution);
        addEntry(execution.getIncidentId(),
                "Runbook " + execution.getRunbookId() + " aprobado", who);
        publisher.publishEvent(new IncidentDomainEvents.RunbookApproved(
                UUID.randomUUID().toString(), Instant.now(), execution.getId().toString(),
                execution.getIncidentId().toString(), who));
        return execution;
    }

    @Transactional
    public RunbookExecution reject(UUID id, String rejectedBy, String reason) {
        requireText(rejectedBy, "rejected_by");
        requireText(reason, "reason");
        RunbookExecution execution = find(id);
        String who = rejectedBy.trim();
        execution.reject(who, reason.trim());
        executions.save(execution);
        addEntry(execution.getIncidentId(),
                "Runbook " + execution.getRunbookId() + " rechazado: " + reason.trim(), who);
        publisher.publishEvent(new IncidentDomainEvents.RunbookRejected(
                UUID.randomUUID().toString(), Instant.now(), execution.getId().toString(),
                execution.getIncidentId().toString(), who, reason.trim()));
        return execution;
    }

    /**
     * Transición APROBADA -> EN_EJECUCIÓN. El bloqueo optimista de la entidad
     * garantiza que solo una llamada concurrente pueda ganar.
     */
    @Transactional
    public RunbookExecution start(UUID id, String actor) {
        RunbookExecution execution = find(id);
        execution.start();
        executions.save(execution);
        addEntry(execution.getIncidentId(),
                "Runbook " + execution.getRunbookId() + " en ejecución", normalizeActor(actor));
        return execution;
    }

    @Transactional
    public RunbookExecution complete(UUID id, boolean success, String resultSummary, String actor) {
        RunbookExecution execution = find(id);
        String summary = resultSummary == null ? "" : resultSummary.trim();
        execution.complete(success, summary);
        executions.save(execution);
        String outcome = success ? "exitoso" : "fallido";
        addEntry(execution.getIncidentId(),
                "Runbook " + execution.getRunbookId() + " " + outcome
                        + (summary.isBlank() ? "" : ": " + summary),
                normalizeActor(actor));
        publisher.publishEvent(new IncidentDomainEvents.RunbookExecuted(
                UUID.randomUUID().toString(), Instant.now(), execution.getId().toString(),
                execution.getIncidentId().toString(), execution.getRunbookId(), success, summary));
        return execution;
    }

    /** Marca como EXPIRED las ejecuciones pendientes que superaron el plazo. */
    @Transactional
    public int expireDue() {
        Instant cutoff = Instant.now().minus(approvalTtl);
        List<RunbookExecution> due = executions.findByStatusAndRequestedAtBefore(
                RunbookExecutionStatus.PENDING_APPROVAL, cutoff);
        for (RunbookExecution execution : due) {
            execution.expire();
            executions.save(execution);
            addEntry(execution.getIncidentId(),
                    "Runbook " + execution.getRunbookId() + " expirado sin aprobación", SYSTEM_ACTOR);
        }
        return due.size();
    }

    private RunbookExecution find(UUID id) {
        return executions.findById(id).orElseThrow(() -> new RunbookExecutionNotFoundException(id));
    }

    private TimelineEntry addEntry(UUID incidentId, String message, String actor) {
        return timeline.save(TimelineEntry.of(incidentId, EntryKind.RUNBOOK_EXECUTED, message,
                normalizeActor(actor)));
    }

    private static String normalizeActor(String actor) {
        return (actor == null || actor.isBlank()) ? SYSTEM_ACTOR : actor.trim();
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " is required");
        }
    }
}

package com.beacon.incidents.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.beacon.incidents.domain.EntryKind;
import com.beacon.incidents.domain.Incident;
import com.beacon.incidents.domain.IncidentNotFoundException;
import com.beacon.incidents.domain.InvalidRunbookTransitionException;
import com.beacon.incidents.domain.RunbookExecution;
import com.beacon.incidents.domain.RunbookExecutionNotFoundException;
import com.beacon.incidents.domain.RunbookExecutionStatus;
import com.beacon.incidents.domain.RunbookRisk;
import com.beacon.incidents.domain.Severity;
import com.beacon.incidents.domain.TimelineEntry;
import com.beacon.incidents.repository.IncidentRepository;
import com.beacon.incidents.repository.RunbookExecutionRepository;
import com.beacon.incidents.repository.TimelineEntryRepository;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class RunbookExecutionServiceTest {

    @Mock
    RunbookExecutionRepository executions;

    @Mock
    IncidentRepository incidents;

    @Mock
    TimelineEntryRepository timeline;

    @Mock
    ApplicationEventPublisher publisher;

    private static final Map<String, String> PARAMS =
            Map.of("namespace", "demo-apps", "deployment", "demo-api");

    Incident incident;
    RunbookExecutionService service;

    @BeforeEach
    void setUp() {
        service = new RunbookExecutionService(executions, incidents, timeline, publisher, true,
                Duration.ofMinutes(30));
        incident = Incident.open("demo", "demo-api", Severity.HIGH);
        lenient().when(incidents.findById(incident.getId())).thenReturn(Optional.of(incident));
        lenient().when(executions.save(any(RunbookExecution.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(timeline.save(any(TimelineEntry.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private RunbookExecution pending() {
        return RunbookExecution.request(incident.getId(), "restart_deployment", PARAMS,
                RunbookRisk.MEDIUM, "ana");
    }

    @Test
    void createSavesPendingExecutionAndPublishesRequested() {
        RunbookExecution execution = service.create(incident.getId(), "restart_deployment", PARAMS,
                RunbookRisk.MEDIUM, "ana");

        assertEquals(RunbookExecutionStatus.PENDING_APPROVAL, execution.getStatus());
        assertEquals("ana", execution.getRequestedBy());
        verify(publisher).publishEvent(any(IncidentDomainEvents.RunbookRequested.class));

        ArgumentCaptor<TimelineEntry> captor = ArgumentCaptor.forClass(TimelineEntry.class);
        verify(timeline).save(captor.capture());
        assertEquals(EntryKind.RUNBOOK_EXECUTED, captor.getValue().getKind());
        assertEquals("ana", captor.getValue().getActor());
    }

    @Test
    void createRejectsUnknownIncident() {
        UUID unknown = UUID.randomUUID();
        when(incidents.findById(unknown)).thenReturn(Optional.empty());

        assertThrows(IncidentNotFoundException.class,
                () -> service.create(unknown, "restart_deployment", PARAMS, RunbookRisk.MEDIUM, "ana"));
        verify(executions, never()).save(any());
    }

    @Test
    void createRequiresNamespaceAndDeployment() {
        assertThrows(IllegalArgumentException.class,
                () -> service.create(incident.getId(), "restart_deployment",
                        Map.of("namespace", "demo-apps"), RunbookRisk.MEDIUM, "ana"));
    }

    @Test
    void createRejectsSecondActiveExecutionForSameWorkload() {
        when(executions.existsByWorkloadKeyAndStatusIn(eq("demo-apps/demo-api"), any()))
                .thenReturn(true);

        assertThrows(InvalidRunbookTransitionException.class,
                () -> service.create(incident.getId(), "restart_deployment", PARAMS,
                        RunbookRisk.MEDIUM, "ana"));
        verify(executions, never()).save(any());
    }

    @Test
    void approveByAnotherUserMovesToApproved() {
        RunbookExecution execution = pending();
        when(executions.findById(execution.getId())).thenReturn(Optional.of(execution));

        RunbookExecution approved = service.approve(execution.getId(), "bea");

        assertEquals(RunbookExecutionStatus.APPROVED, approved.getStatus());
        assertEquals("bea", approved.getApprovedBy());
        assertNotNull(approved.getApprovedAt());
        verify(publisher).publishEvent(any(IncidentDomainEvents.RunbookApproved.class));
    }

    @Test
    void approveRejectsSelfApproval() {
        RunbookExecution execution = pending();
        when(executions.findById(execution.getId())).thenReturn(Optional.of(execution));

        assertThrows(InvalidRunbookTransitionException.class,
                () -> service.approve(execution.getId(), "ana"));
        verify(publisher, never()).publishEvent(any(Object.class));
    }

    @Test
    void approveAllowsSelfApprovalWhenFourEyesDisabled() {
        RunbookExecutionService permissive = new RunbookExecutionService(executions, incidents,
                timeline, publisher, false, Duration.ofMinutes(30));
        RunbookExecution execution = pending();
        when(executions.findById(execution.getId())).thenReturn(Optional.of(execution));

        RunbookExecution approved = permissive.approve(execution.getId(), "ana");

        assertEquals(RunbookExecutionStatus.APPROVED, approved.getStatus());
    }

    @Test
    void approveRejectsExpiredExecution() {
        RunbookExecutionService strict = new RunbookExecutionService(executions, incidents,
                timeline, publisher, true, Duration.ofMinutes(-1));
        RunbookExecution execution = pending();
        when(executions.findById(execution.getId())).thenReturn(Optional.of(execution));

        assertThrows(InvalidRunbookTransitionException.class,
                () -> strict.approve(execution.getId(), "bea"));
    }

    @Test
    void approveRejectsAlreadyApprovedExecution() {
        RunbookExecution execution = pending();
        execution.approve("bea", true);
        when(executions.findById(execution.getId())).thenReturn(Optional.of(execution));

        assertThrows(InvalidRunbookTransitionException.class,
                () -> service.approve(execution.getId(), "carla"));
    }

    @Test
    void rejectSetsReasonAndPublishes() {
        RunbookExecution execution = pending();
        when(executions.findById(execution.getId())).thenReturn(Optional.of(execution));

        RunbookExecution rejected = service.reject(execution.getId(), "bea", "no es seguro");

        assertEquals(RunbookExecutionStatus.REJECTED, rejected.getStatus());
        assertEquals("no es seguro", rejected.getReason());
        verify(publisher).publishEvent(any(IncidentDomainEvents.RunbookRejected.class));
    }

    @Test
    void startWinsOnlyOnce() {
        RunbookExecution execution = pending();
        execution.approve("bea", true);
        when(executions.findById(execution.getId())).thenReturn(Optional.of(execution));

        RunbookExecution running = service.start(execution.getId(), "system");
        assertEquals(RunbookExecutionStatus.RUNNING, running.getStatus());
        assertNotNull(running.getStartedAt());

        assertThrows(InvalidRunbookTransitionException.class,
                () -> service.start(execution.getId(), "system"));
    }

    @Test
    void completeMarksSuccessAndPublishesExecuted() {
        RunbookExecution execution = pending();
        execution.approve("bea", true);
        execution.start();
        when(executions.findById(execution.getId())).thenReturn(Optional.of(execution));

        RunbookExecution done = service.complete(execution.getId(), true, "rollout complete", "system");

        assertEquals(RunbookExecutionStatus.SUCCEEDED, done.getStatus());
        assertEquals("rollout complete", done.getResultSummary());
        assertNotNull(done.getFinishedAt());
        verify(publisher).publishEvent(any(IncidentDomainEvents.RunbookExecuted.class));
    }

    @Test
    void completeMarksFailure() {
        RunbookExecution execution = pending();
        execution.approve("bea", true);
        execution.start();
        when(executions.findById(execution.getId())).thenReturn(Optional.of(execution));

        RunbookExecution done = service.complete(execution.getId(), false, "timeout", "system");

        assertEquals(RunbookExecutionStatus.FAILED, done.getStatus());
    }

    @Test
    void expireDueMarksPendingExecutions() {
        RunbookExecution execution = pending();
        when(executions.findByStatusAndRequestedAtBefore(eq(RunbookExecutionStatus.PENDING_APPROVAL), any()))
                .thenReturn(List.of(execution));

        int expired = service.expireDue();

        assertEquals(1, expired);
        assertEquals(RunbookExecutionStatus.EXPIRED, execution.getStatus());
    }

    @Test
    void getThrowsWhenMissing() {
        UUID id = UUID.randomUUID();
        when(executions.findById(id)).thenReturn(Optional.empty());

        assertThrows(RunbookExecutionNotFoundException.class, () -> service.get(id));
    }

    @Test
    void listFiltersByIncident() {
        when(executions.findByIncidentId(eq(incident.getId()), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(pending()), PageRequest.of(0, 20), 1));

        RunbookExecutionPage page = service.list(incident.getId(), null, 0, 0);

        assertEquals(1, page.items().size());
    }
}

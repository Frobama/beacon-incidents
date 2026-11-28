package com.beacon.incidents.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.beacon.incidents.domain.EntryKind;
import com.beacon.incidents.domain.Incident;
import com.beacon.incidents.domain.IncidentNotFoundException;
import com.beacon.incidents.domain.IncidentStatus;
import com.beacon.incidents.domain.InvalidTransitionException;
import com.beacon.incidents.domain.Severity;
import com.beacon.incidents.domain.TimelineEntry;
import com.beacon.incidents.repository.IncidentRepository;
import com.beacon.incidents.repository.TimelineEntryRepository;
import com.beacon.incidents.v1.ReportAlertRequest;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

@ExtendWith(MockitoExtension.class)
class IncidentServiceTest {

    @Mock
    IncidentRepository incidents;

    @Mock
    TimelineEntryRepository timeline;

    @Mock
    ApplicationEventPublisher eventPublisher;

    IncidentService service;

    @BeforeEach
    void setUp() {
        service = new IncidentService(incidents, timeline, eventPublisher, Duration.ofMinutes(30));
        lenient().when(incidents.save(any(Incident.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(timeline.save(any(TimelineEntry.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void createSavesIncidentAndLeavesTimelineEntry() {
        IncidentView view = service.create("  DB down  ", "checkout", Severity.HIGH, "ana");

        assertEquals("DB down", view.incident().getTitle());
        assertEquals(IncidentStatus.TRIGGERED, view.incident().getStatus());
        assertNotNull(view.incident().getId());

        ArgumentCaptor<TimelineEntry> captor = ArgumentCaptor.forClass(TimelineEntry.class);
        verify(timeline).save(captor.capture());
        assertEquals(EntryKind.STATUS_CHANGED, captor.getValue().getKind());
        assertEquals("ana", captor.getValue().getActor());
        verify(eventPublisher).publishEvent(any(IncidentDomainEvents.Opened.class));
    }

    @Test
    void createUsesSystemActorWhenBlank() {
        service.create("t", "svc", Severity.LOW, " ");

        ArgumentCaptor<TimelineEntry> captor = ArgumentCaptor.forClass(TimelineEntry.class);
        verify(timeline).save(captor.capture());
        assertEquals("system", captor.getValue().getActor());
    }

    @Test
    void createRejectsBlankTitle() {
        assertThrows(IllegalArgumentException.class, () -> service.create(" ", "svc", Severity.LOW, "ana"));
        verify(incidents, never()).save(any());
    }

    @Test
    void acknowledgeSetsAssigneeAndLogsTransition() {
        Incident incident = Incident.open("t", "svc", Severity.HIGH);
        when(incidents.findById(incident.getId())).thenReturn(Optional.of(incident));

        IncidentView view = service.updateStatus(incident.getId(), IncidentStatus.ACKNOWLEDGED, "ana");

        assertEquals(IncidentStatus.ACKNOWLEDGED, view.incident().getStatus());
        assertEquals("ana", view.incident().getAssigneeId());

        ArgumentCaptor<TimelineEntry> captor = ArgumentCaptor.forClass(TimelineEntry.class);
        verify(timeline).save(captor.capture());
        assertEquals(EntryKind.STATUS_CHANGED, captor.getValue().getKind());
        verify(eventPublisher).publishEvent(any(IncidentDomainEvents.Acknowledged.class));
    }

    @Test
    void resolveSetsResolvedAt() {
        Incident incident = Incident.open("t", "svc", Severity.HIGH);
        when(incidents.findById(incident.getId())).thenReturn(Optional.of(incident));

        IncidentView view = service.updateStatus(incident.getId(), IncidentStatus.RESOLVED, "ana");

        assertNotNull(view.incident().getResolvedAt());
        verify(eventPublisher).publishEvent(any(IncidentDomainEvents.Resolved.class));
    }

    @Test
    void reportAlertCreatesIncidentAndAssociatesAlert() {
        when(incidents.findFirstByServiceAndStatusInAndUpdatedAtGreaterThanEqualOrderByUpdatedAtDesc(
                org.mockito.ArgumentMatchers.eq("checkout"), any(), any())).thenReturn(Optional.empty());
        ReportAlertRequest request = reportAlert("alert-123", "Checkout unavailable", "checkout",
                com.beacon.common.v1.Severity.SEVERITY_HIGH);

        ReportAlertResult result = service.reportAlert(request);

        assertTrue(result.incidentCreated());
        ArgumentCaptor<Incident> incidentCaptor = ArgumentCaptor.forClass(Incident.class);
        verify(incidents).save(incidentCaptor.capture());
        assertTrue(incidentCaptor.getValue().getAlertIds().contains("alert-123"));
        ArgumentCaptor<TimelineEntry> entryCaptor = ArgumentCaptor.forClass(TimelineEntry.class);
        verify(timeline, times(2)).save(entryCaptor.capture());
        assertEquals(EntryKind.STATUS_CHANGED, entryCaptor.getAllValues().get(0).getKind());
        assertEquals(EntryKind.ALERT_ATTACHED, entryCaptor.getAllValues().get(1).getKind());
        verify(eventPublisher).publishEvent(any(IncidentDomainEvents.Opened.class));
        verify(eventPublisher).publishEvent(any(IncidentDomainEvents.AlertAttached.class));
    }

    @Test
    void reportAlertAttachesToRecentIncidentAndRaisesSeverity() {
        Incident incident = Incident.open("Existing issue", "checkout", Severity.LOW);
        when(incidents.findFirstByServiceAndStatusInAndUpdatedAtGreaterThanEqualOrderByUpdatedAtDesc(
                org.mockito.ArgumentMatchers.eq("checkout"), any(), any())).thenReturn(Optional.of(incident));

        ReportAlertResult result = service.reportAlert(reportAlert("alert-456", "Checkout unavailable", "checkout",
                com.beacon.common.v1.Severity.SEVERITY_CRITICAL));

        assertEquals(incident.getId(), result.incidentId());
        assertEquals(Severity.CRITICAL, incident.getSeverity());
        assertTrue(incident.getAlertIds().contains("alert-456"));
        ArgumentCaptor<TimelineEntry> entryCaptor = ArgumentCaptor.forClass(TimelineEntry.class);
        verify(timeline, times(2)).save(entryCaptor.capture());
        assertEquals(EntryKind.ALERT_ATTACHED, entryCaptor.getAllValues().get(0).getKind());
        verify(eventPublisher).publishEvent(any(IncidentDomainEvents.SeverityChanged.class));
        verify(eventPublisher).publishEvent(any(IncidentDomainEvents.AlertAttached.class));
        verify(eventPublisher, never()).publishEvent(any(IncidentDomainEvents.Opened.class));
    }

    @Test
    void reportAlertIsIdempotentByAlertId() {
        Incident incident = Incident.open("Existing issue", "checkout", Severity.HIGH);
        when(incidents.findByAlertId("alert-789")).thenReturn(Optional.of(incident));

        ReportAlertResult result = service.reportAlert(reportAlert("alert-789", "Retry", "checkout",
                com.beacon.common.v1.Severity.SEVERITY_CRITICAL));

        assertEquals(incident.getId(), result.incidentId());
        assertFalse(result.incidentCreated());
        verify(incidents, never()).save(any());
        verify(timeline, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    void invalidTransitionIsRejectedAndNothingIsLogged() {
        Incident incident = Incident.open("t", "svc", Severity.HIGH);
        when(incidents.findById(incident.getId())).thenReturn(Optional.of(incident));

        assertThrows(InvalidTransitionException.class,
                () -> service.updateStatus(incident.getId(), IncidentStatus.POSTMORTEM, "ana"));
        verify(timeline, never()).save(any());
    }

    @Test
    void getThrowsWhenIncidentDoesNotExist() {
        UUID id = UUID.randomUUID();
        when(incidents.findById(id)).thenReturn(Optional.empty());

        assertThrows(IncidentNotFoundException.class, () -> service.get(id));
    }

    @Test
    void addTimelineEntryRequiresExistingIncident() {
        UUID id = UUID.randomUUID();
        when(incidents.findById(id)).thenReturn(Optional.empty());

        assertThrows(IncidentNotFoundException.class,
                () -> service.addTimelineEntry(id, EntryKind.NOTE, "hola", "ana"));
    }

    @Test
    void listUsesDefaultPageSizeWhenNotProvided() {
        Incident incident = Incident.open("t", "svc", Severity.LOW);
        when(incidents.findAll(ArgumentMatchers.<Specification<Incident>>any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(incident), PageRequest.of(0, 20), 1));

        IncidentPage page = service.list(null, null, null, 0, 0);

        assertEquals(1, page.items().size());
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(incidents).findAll(ArgumentMatchers.<Specification<Incident>>any(), captor.capture());
        assertEquals(20, captor.getValue().getPageSize());
    }

    @Test
    void listCapsPageSize() {
        when(incidents.findAll(ArgumentMatchers.<Specification<Incident>>any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        service.list(null, null, null, 10_000, 0);

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(incidents).findAll(ArgumentMatchers.<Specification<Incident>>any(), captor.capture());
        assertEquals(100, captor.getValue().getPageSize());
    }

    private static ReportAlertRequest reportAlert(String alertId, String title, String service,
                                                  com.beacon.common.v1.Severity severity) {
        return ReportAlertRequest.newBuilder()
                .setAlertId(alertId)
                .setTitle(title)
                .setService(service)
                .setSeverity(severity)
                .build();
    }
}

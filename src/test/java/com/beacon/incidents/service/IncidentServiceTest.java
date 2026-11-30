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
import com.beacon.incidents.domain.Postmortem;
import com.beacon.incidents.domain.PostmortemNotFoundException;
import com.beacon.incidents.domain.PostmortemOrigin;
import com.beacon.incidents.domain.PostmortemStatus;
import com.beacon.incidents.domain.Severity;
import com.beacon.incidents.domain.TimelineEntry;
import com.beacon.incidents.repository.IncidentRepository;
import com.beacon.incidents.repository.PostmortemRepository;
import com.beacon.incidents.repository.TimelineEntryRepository;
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
    PostmortemRepository postmortems;

    @Mock
    ApplicationEventPublisher publisher;

    IncidentService service;

    @BeforeEach
    void setUp() {
        service = new IncidentService(incidents, timeline, postmortems, publisher);
        lenient().when(incidents.save(any(Incident.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(timeline.save(any(TimelineEntry.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(postmortems.save(any(Postmortem.class))).thenAnswer(inv -> inv.getArgument(0));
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
    }

    @Test
    void resolveSetsResolvedAt() {
        Incident incident = Incident.open("t", "svc", Severity.HIGH);
        when(incidents.findById(incident.getId())).thenReturn(Optional.of(incident));

        IncidentView view = service.updateStatus(incident.getId(), IncidentStatus.RESOLVED, "ana");

        assertNotNull(view.incident().getResolvedAt());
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

    @Test
    void savePostmortemCreatesDraftAndLogsMcpTimeline() {
        Incident incident = Incident.open("t", "svc", Severity.HIGH);
        when(incidents.findById(incident.getId())).thenReturn(Optional.of(incident));
        when(postmortems.findById(incident.getId())).thenReturn(Optional.empty());

        Postmortem postmortem = service.savePostmortem(
                incident.getId(), "# Summary", PostmortemOrigin.MCP, "mcp");

        assertEquals(PostmortemStatus.DRAFT, postmortem.getStatus());
        assertEquals(PostmortemOrigin.MCP, postmortem.getOrigin());
        verify(postmortems).save(postmortem);

        ArgumentCaptor<TimelineEntry> captor = ArgumentCaptor.forClass(TimelineEntry.class);
        verify(timeline).save(captor.capture());
        assertEquals(EntryKind.MCP_ANALYSIS, captor.getValue().getKind());
    }

    @Test
    void publishPostmortemMovesResolvedIncidentToPostmortem() {
        Incident incident = Incident.open("t", "svc", Severity.HIGH);
        incident.transitionTo(IncidentStatus.RESOLVED, "ana");
        Postmortem postmortem = Postmortem.draft(
                incident.getId(), "# Summary", PostmortemOrigin.MCP, "mcp");
        when(incidents.findById(incident.getId())).thenReturn(Optional.of(incident));
        when(postmortems.findById(incident.getId())).thenReturn(Optional.of(postmortem));

        PostmortemPublishResult result = service.publishPostmortem(incident.getId(), "ana");

        assertEquals(IncidentStatus.POSTMORTEM, result.incident().getStatus());
        assertEquals(PostmortemStatus.PUBLISHED, result.postmortem().getStatus());
        assertNotNull(result.postmortem().getPublishedAt());
    }

    @Test
    void publishPostmortemIsIdempotent() {
        Incident incident = Incident.open("t", "svc", Severity.HIGH);
        incident.transitionTo(IncidentStatus.RESOLVED, "ana");
        incident.transitionTo(IncidentStatus.POSTMORTEM, "ana");
        Postmortem postmortem = Postmortem.draft(
                incident.getId(), "# Summary", PostmortemOrigin.HUMAN, "ana");
        postmortem.publish("ana");
        when(incidents.findById(incident.getId())).thenReturn(Optional.of(incident));
        when(postmortems.findById(incident.getId())).thenReturn(Optional.of(postmortem));

        PostmortemPublishResult result = service.publishPostmortem(incident.getId(), "ana");

        assertEquals(PostmortemStatus.PUBLISHED, result.postmortem().getStatus());
        verify(postmortems, never()).save(any(Postmortem.class));
    }

    @Test
    void getPostmortemRejectsMissingPostmortem() {
        Incident incident = Incident.open("t", "svc", Severity.HIGH);
        when(incidents.findById(incident.getId())).thenReturn(Optional.of(incident));
        when(postmortems.findById(incident.getId())).thenReturn(Optional.empty());

        assertThrows(PostmortemNotFoundException.class,
                () -> service.getPostmortem(incident.getId()));
    }

    @Test
    void updateSeverityChangesSeverityAndLogsMcpAnalysis() {
        Incident incident = Incident.open("t", "svc", Severity.LOW);
        when(incidents.findById(incident.getId())).thenReturn(Optional.of(incident));

        IncidentView view = service.updateSeverity(incident.getId(), Severity.CRITICAL, "mcp");

        assertEquals(Severity.CRITICAL, view.incident().getSeverity());
        ArgumentCaptor<TimelineEntry> captor = ArgumentCaptor.forClass(TimelineEntry.class);
        verify(timeline).save(captor.capture());
        assertEquals(EntryKind.MCP_ANALYSIS, captor.getValue().getKind());
    }

    @Test
    void reportAlertCreatesIncidentWhenNoneActive() {
        when(incidents.findByAlertId("a1")).thenReturn(Optional.empty());
        when(incidents.findFirstByServiceAndStatusInAndUpdatedAtGreaterThanEqualOrderByUpdatedAtDesc(
                any(), any(), any())).thenReturn(Optional.empty());

        ReportAlertResult result = service.reportAlert(
                "a1", "CPU alta", "payments-api", Severity.HIGH, null);

        assertTrue(result.incidentCreated());
        assertNotNull(result.incidentId());
        verify(publisher, times(2)).publishEvent(any(Object.class));
    }

    @Test
    void reportAlertAttachesToActiveIncident() {
        Incident active = Incident.open("CPU alta", "payments-api", Severity.HIGH);
        when(incidents.findByAlertId("a2")).thenReturn(Optional.empty());
        when(incidents.findFirstByServiceAndStatusInAndUpdatedAtGreaterThanEqualOrderByUpdatedAtDesc(
                any(), any(), any())).thenReturn(Optional.of(active));

        ReportAlertResult result = service.reportAlert(
                "a2", "CPU alta", "payments-api", Severity.HIGH, null);

        assertFalse(result.incidentCreated());
        assertEquals(active.getId(), result.incidentId());
        assertTrue(active.getAlertIds().contains("a2"));
        verify(publisher).publishEvent(any(Object.class));
    }

    @Test
    void reportAlertIsIdempotentByAlertId() {
        Incident existing = Incident.open("CPU alta", "payments-api", Severity.HIGH);
        when(incidents.findByAlertId("a3")).thenReturn(Optional.of(existing));

        ReportAlertResult result = service.reportAlert(
                "a3", "CPU alta", "payments-api", Severity.HIGH, null);

        assertFalse(result.incidentCreated());
        assertEquals(existing.getId(), result.incidentId());
        verify(incidents, never()).save(any());
        verify(publisher, never()).publishEvent(any(Object.class));
    }
}

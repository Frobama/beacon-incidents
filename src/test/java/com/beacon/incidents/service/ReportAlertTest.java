package com.beacon.incidents.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.beacon.incidents.domain.EntryKind;
import com.beacon.incidents.domain.Incident;
import com.beacon.incidents.domain.IncidentStatus;
import com.beacon.incidents.domain.Severity;
import com.beacon.incidents.domain.TimelineEntry;
import com.beacon.incidents.event.IncidentOpenedEvent;
import com.beacon.incidents.event.IncidentSeverityChangedEvent;
import com.beacon.incidents.repository.IncidentLocks;
import com.beacon.incidents.repository.IncidentRepository;
import com.beacon.incidents.repository.TimelineEntryRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class ReportAlertTest {

    @Mock IncidentRepository incidents;
    @Mock TimelineEntryRepository timeline;
    @Mock IncidentLocks locks;
    @Mock ApplicationEventPublisher events;

    IncidentService service;

    @BeforeEach
    void setUp() {
        service = new IncidentService(incidents, timeline, locks, events, Duration.ofMinutes(30));
        lenient().when(incidents.save(any(Incident.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(timeline.save(any(TimelineEntry.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void abreUnIncidenteCuandoNoHayAbierto() {
        when(incidents.findByAlertId("a-1")).thenReturn(Optional.empty());
        when(incidents.findOpenByService(eq("checkout"), any(), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of());

        AlertReport report = service.reportAlert("a-1", "Latencia", "checkout", Severity.HIGH);

        assertTrue(report.created());
        ArgumentCaptor<Incident> saved = ArgumentCaptor.forClass(Incident.class);
        verify(incidents, times(2)).save(saved.capture());
        assertEquals("checkout", saved.getAllValues().get(0).getService());
        assertEquals(Severity.HIGH, saved.getValue().getSeverity());
        assertEquals(IncidentStatus.TRIGGERED, saved.getValue().getStatus());
        verify(events).publishEvent(any(IncidentOpenedEvent.class));

        ArgumentCaptor<TimelineEntry> entries = ArgumentCaptor.forClass(TimelineEntry.class);
        verify(timeline, times(2)).save(entries.capture());
        assertEquals(List.of(EntryKind.STATUS_CHANGED, EntryKind.ALERT_ATTACHED),
                entries.getAllValues().stream().map(TimelineEntry::getKind).toList());
    }

    @Test
    void asociaLaAlertaAUnIncidenteAbierto() {
        Incident abierto = Incident.open("Latencia", "checkout", Severity.MEDIUM);
        when(incidents.findByAlertId("a-2")).thenReturn(Optional.empty());
        when(incidents.findOpenByService(eq("checkout"), any(), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(abierto));

        AlertReport report = service.reportAlert("a-2", "Latencia", "checkout", Severity.LOW);

        assertFalse(report.created());
        assertEquals(abierto.getId(), report.incidentId());
        assertTrue(abierto.getAlertIds().contains("a-2"));
        verify(events, never()).publishEvent(any(IncidentOpenedEvent.class));

        ArgumentCaptor<TimelineEntry> entries = ArgumentCaptor.forClass(TimelineEntry.class);
        verify(timeline).save(entries.capture());
        assertEquals(EntryKind.ALERT_ATTACHED, entries.getValue().getKind());
        assertEquals("alerts", entries.getValue().getActor());
    }

    @Test
    void esIdempotentePorAlertIdYNoVuelveAGuardar() {
        Incident existente = Incident.open("t", "checkout", Severity.HIGH);
        existente.attachAlert("a-3");
        when(incidents.findByAlertId("a-3")).thenReturn(Optional.of(existente));

        AlertReport report = service.reportAlert("a-3", "t", "checkout", Severity.CRITICAL);

        assertFalse(report.created());
        assertEquals(existente.getId(), report.incidentId());
        verify(incidents, never()).save(any());
        verify(timeline, never()).save(any());
    }

    @Test
    void tomaElLockAntesDeComprobarLaIdempotencia() {
        when(incidents.findByAlertId("a-4")).thenReturn(Optional.empty());
        when(incidents.findOpenByService(eq("checkout"), any(), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of());

        service.reportAlert("a-4", "t", "checkout", Severity.LOW);

        InOrder order = inOrder(locks, incidents);
        order.verify(locks).lockService("checkout");
        order.verify(incidents).findByAlertId("a-4");
    }

    @Test
    void subeLaSeveridadYPublicaElCambio() {
        Incident abierto = Incident.open("t", "checkout", Severity.LOW);
        when(incidents.findByAlertId("a-5")).thenReturn(Optional.empty());
        when(incidents.findOpenByService(eq("checkout"), any(), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(abierto));

        service.reportAlert("a-5", "t", "checkout", Severity.CRITICAL);

        assertEquals(Severity.CRITICAL, abierto.getSeverity());
        verify(events).publishEvent(any(IncidentSeverityChangedEvent.class));
        ArgumentCaptor<TimelineEntry> entries = ArgumentCaptor.forClass(TimelineEntry.class);
        verify(timeline, times(2)).save(entries.capture());
        assertEquals(List.of(EntryKind.ALERT_ATTACHED, EntryKind.STATUS_CHANGED),
                entries.getAllValues().stream().map(TimelineEntry::getKind).toList());
    }

    @Test
    void noBajaLaSeveridad() {
        Incident abierto = Incident.open("t", "checkout", Severity.CRITICAL);
        when(incidents.findByAlertId("a-6")).thenReturn(Optional.empty());
        when(incidents.findOpenByService(eq("checkout"), any(), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(abierto));

        service.reportAlert("a-6", "t", "checkout", Severity.LOW);

        assertEquals(Severity.CRITICAL, abierto.getSeverity());
        verify(events, never()).publishEvent(any(IncidentSeverityChangedEvent.class));
        verify(timeline, times(1)).save(any());
    }

    @Test
    void exigeAlertId() {
        assertThrows(IllegalArgumentException.class,
                () -> service.reportAlert(" ", "t", "checkout", Severity.LOW));
        verify(locks, never()).lockService(anyString());
    }

    @Test
    void usaLaVentanaConfigurada() {
        when(incidents.findByAlertId("a-7")).thenReturn(Optional.empty());
        when(incidents.findOpenByService(eq("checkout"), any(), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of());

        Instant antes = Instant.now().minus(Duration.ofMinutes(30));
        service.reportAlert("a-7", "t", "checkout", Severity.LOW);

        ArgumentCaptor<Instant> since = ArgumentCaptor.forClass(Instant.class);
        verify(incidents).findOpenByService(eq("checkout"), any(), since.capture(), any(Pageable.class));
        assertFalse(since.getValue().isBefore(antes.minusSeconds(5)));
        assertFalse(since.getValue().isAfter(Instant.now()));
    }
}

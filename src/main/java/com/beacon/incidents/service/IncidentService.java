package com.beacon.incidents.service;

import com.beacon.incidents.domain.EntryKind;
import com.beacon.incidents.domain.Incident;
import com.beacon.incidents.domain.IncidentNotFoundException;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IncidentService {

    static final int DEFAULT_PAGE_SIZE = 20;
    static final int MAX_PAGE_SIZE = 100;
    private static final String SYSTEM_ACTOR = "system";
    private static final String ALERTS_ACTOR = "alerts";

    private static final List<IncidentStatus> OPEN_STATUSES =
            List.of(IncidentStatus.TRIGGERED, IncidentStatus.ACKNOWLEDGED, IncidentStatus.MITIGATING);

    private final IncidentRepository incidents;
    private final TimelineEntryRepository timeline;
    private final IncidentLocks locks;
    private final ApplicationEventPublisher events;
    private final Duration correlationWindow;

    public IncidentService(IncidentRepository incidents, TimelineEntryRepository timeline) {
        this(incidents, timeline, null, null, Duration.ofMinutes(30));
    }

    @Autowired
    public IncidentService(IncidentRepository incidents,
                           TimelineEntryRepository timeline,
                           IncidentLocks locks,
                           ApplicationEventPublisher events,
                           @Value("${beacon.correlation.window:PT30M}") Duration correlationWindow) {
        this.incidents = incidents;
        this.timeline = timeline;
        this.locks = locks;
        this.events = events;
        this.correlationWindow = correlationWindow;
    }

    @Transactional
    public IncidentView create(String title, String service, Severity severity, String actor) {
        requireText(title, "title");
        requireText(service, "service");
        if (severity == null) {
            throw new IllegalArgumentException("severity is required");
        }
        Incident incident = incidents.save(Incident.open(title.trim(), service.trim(), severity));
        addEntry(incident.getId(), EntryKind.STATUS_CHANGED,
                "Incidente creado con severidad " + severity, actor);
        publishOpened(incident);
        return view(incident);
    }

    @Transactional(readOnly = true)
    public IncidentView get(UUID id) {
        return view(find(id));
    }

    @Transactional(readOnly = true)
    public IncidentPage list(IncidentStatus status, Severity severity, String service,
                             int pageSize, int pageIndex) {
        int size = pageSize <= 0 ? DEFAULT_PAGE_SIZE : Math.min(pageSize, MAX_PAGE_SIZE);
        Page<Incident> page = incidents.findAll(
                IncidentSpecs.filter(status, severity, service),
                PageRequest.of(pageIndex, size, Sort.by(Sort.Direction.DESC, "createdAt")));
        return new IncidentPage(page.getContent(), page.hasNext());
    }

    @Transactional
    public IncidentView updateStatus(UUID id, IncidentStatus next, String actor) {
        if (next == null) {
            throw new IllegalArgumentException("status is required");
        }
        Incident incident = find(id);
        IncidentStatus previous = incident.getStatus();
        incident.transitionTo(next, actor);
        addEntry(id, EntryKind.STATUS_CHANGED, "Estado: " + previous + " → " + next, actor);

        String who = actorOrSystem(actor);
        switch (next) {
            case ACKNOWLEDGED -> events.publishEvent(new com.beacon.incidents.event.IncidentAcknowledgedEvent(
                    UUID.randomUUID(), Instant.now(), id, who));
            case RESOLVED -> events.publishEvent(new com.beacon.incidents.event.IncidentResolvedEvent(
                    UUID.randomUUID(), Instant.now(), id, who));
            default -> {
                // MITIGATING y POSTMORTEM no tienen evento propio en Fase 2.
            }
        }
        return view(incident);
    }

    @Transactional
    public TimelineEntry addTimelineEntry(UUID incidentId, EntryKind kind, String message, String actor) {
        requireText(message, "message");
        if (kind == null) {
            throw new IllegalArgumentException("kind is required");
        }
        find(incidentId);
        return addEntry(incidentId, kind, message.trim(), actor);
    }

    /**
     * Correlaciona una alerta con un incidente abierto del mismo servicio o abre
     * uno nuevo. Idempotente por alert_id.
     *
     * <p>No se guardan fingerprint, source, labels ni received_at: Alertas es la
     * fuente de verdad de esos datos y el backend los consulta por gRPC.
     */
    @Transactional
    public AlertReport reportAlert(String alertId, String title, String service, Severity severity) {
        requireText(alertId, "alert_id");
        requireText(title, "title");
        requireText(service, "service");
        if (severity == null) {
            throw new IllegalArgumentException("severity is required");
        }
        String alert = alertId.trim();
        String svc = service.trim();

        // Serializa por servicio: dos alertas simultáneas no abren dos incidentes.
        locks.lockService(svc);

        Optional<Incident> already = incidents.findByAlertId(alert);
        if (already.isPresent()) {
            return new AlertReport(already.get().getId(), false);
        }

        Instant since = Instant.now().minus(correlationWindow);
        List<Incident> open = incidents.findOpenByService(
                svc, OPEN_STATUSES, since, PageRequest.of(0, 1));
        boolean created = open.isEmpty();

        Incident incident;
        if (created) {
            incident = incidents.save(Incident.open(title.trim(), svc, severity));
            addEntry(incident.getId(), EntryKind.STATUS_CHANGED,
                    "Incidente creado con severidad " + severity, ALERTS_ACTOR);
            publishOpened(incident);
        } else {
            incident = open.get(0);
        }

        if (incident.attachAlert(alert)) {
            incidents.save(incident);
            addEntry(incident.getId(), EntryKind.ALERT_ATTACHED,
                    "Alerta asociada: " + title.trim(), ALERTS_ACTOR);
        }

        Severity previous = incident.getSeverity();
        if (incident.raiseSeverity(severity)) {
            incidents.save(incident);
            addEntry(incident.getId(), EntryKind.STATUS_CHANGED,
                    "Severidad: " + previous + " → " + severity, ALERTS_ACTOR);
            events.publishEvent(new IncidentSeverityChangedEvent(
                    UUID.randomUUID(), Instant.now(), incident.getId(), previous, severity, ALERTS_ACTOR));
        }

        return new AlertReport(incident.getId(), created);
    }

    private void publishOpened(Incident incident) {
        events.publishEvent(new IncidentOpenedEvent(
                UUID.randomUUID(), Instant.now(), incident.getId(),
                incident.getTitle(), incident.getService(), incident.getSeverity()));
    }

    private Incident find(UUID id) {
        return incidents.findById(id).orElseThrow(() -> new IncidentNotFoundException(id));
    }

    private TimelineEntry addEntry(UUID incidentId, EntryKind kind, String message, String actor) {
        String who = (actor == null || actor.isBlank()) ? SYSTEM_ACTOR : actor.trim();
        return timeline.save(TimelineEntry.of(incidentId, kind, message, who));
    }

    private String actorOrSystem(String actor) {
        return (actor == null || actor.isBlank()) ? SYSTEM_ACTOR : actor.trim();
    }

    private IncidentView view(Incident incident) {
        return new IncidentView(incident, timeline.findByIncidentIdOrderByCreatedAtAsc(incident.getId()));
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " is required");
        }
    }
}

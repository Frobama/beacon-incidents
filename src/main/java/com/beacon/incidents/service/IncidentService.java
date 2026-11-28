package com.beacon.incidents.service;

import com.beacon.incidents.domain.EntryKind;
import com.beacon.incidents.domain.Incident;
import com.beacon.incidents.domain.IncidentNotFoundException;
import com.beacon.incidents.domain.IncidentStatus;
import com.beacon.incidents.domain.Severity;
import com.beacon.incidents.domain.TimelineEntry;
import com.beacon.incidents.repository.IncidentRepository;
import com.beacon.incidents.repository.TimelineEntryRepository;
import com.beacon.incidents.v1.ReportAlertRequest;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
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
    private static final int ALERT_LOCK_NAMESPACE = 1;
    private static final int SERVICE_LOCK_NAMESPACE = 2;
    private static final List<IncidentStatus> OPEN_STATUSES =
            List.of(IncidentStatus.TRIGGERED, IncidentStatus.ACKNOWLEDGED, IncidentStatus.MITIGATING);

    private final IncidentRepository incidents;
    private final TimelineEntryRepository timeline;
    private final ApplicationEventPublisher eventPublisher;
    private final Duration correlationWindow;

    public IncidentService(IncidentRepository incidents, TimelineEntryRepository timeline,
                           ApplicationEventPublisher eventPublisher,
                           @Value("${beacon.incidents.correlation-window:PT30M}") Duration correlationWindow) {
        this.incidents = incidents;
        this.timeline = timeline;
        this.eventPublisher = eventPublisher;
        if (correlationWindow == null || correlationWindow.isZero() || correlationWindow.isNegative()) {
            throw new IllegalArgumentException("correlation window must be positive");
        }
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

    @Transactional
    public ReportAlertResult reportAlert(ReportAlertRequest request) {
        String alertId = requireText(request.getAlertId(), "alert_id");
        String title = requireText(request.getTitle(), "title");
        String service = requireText(request.getService(), "service");
        Severity severity = com.beacon.incidents.grpc.ProtoMapper.severityRequired(request.getSeverity());
        if (alertId.length() > 100) {
            throw new IllegalArgumentException("alert_id must be at most 100 characters");
        }
        if (title.length() > 255) {
            throw new IllegalArgumentException("title must be at most 255 characters");
        }
        if (service.length() > 100) {
            throw new IllegalArgumentException("service must be at most 100 characters");
        }
        alertId = alertId.trim();
        title = title.trim();
        service = service.trim();

        incidents.acquireTransactionLock(ALERT_LOCK_NAMESPACE, alertId);
        incidents.acquireTransactionLock(SERVICE_LOCK_NAMESPACE, service);
        var existingAlertIncident = incidents.findByAlertId(alertId);
        if (existingAlertIncident.isPresent()) {
            return new ReportAlertResult(existingAlertIncident.get().getId(), false);
        }

        Instant activitySince = Instant.now().minus(correlationWindow);
        Incident incident = incidents.findFirstByServiceAndStatusInAndUpdatedAtGreaterThanEqualOrderByUpdatedAtDesc(
                service, OPEN_STATUSES, activitySince).orElse(null);
        if (incident == null) {
            incident = incidents.save(Incident.open(title, service, severity));
            incident.attachAlert(alertId);
            addEntry(incident.getId(), EntryKind.STATUS_CHANGED,
                    "Incidente creado con severidad " + severity, ALERTS_ACTOR);
            addEntry(incident.getId(), EntryKind.ALERT_ATTACHED,
                    "Alerta asociada: " + alertId, ALERTS_ACTOR);
            publishOpened(incident);
            publishAlertAttached(incident.getId(), alertId);
            return new ReportAlertResult(incident.getId(), true);
        }

        Severity previousSeverity = incident.getSeverity();
        incident.attachAlert(alertId);
        incidents.save(incident);
        addEntry(incident.getId(), EntryKind.ALERT_ATTACHED, "Alerta asociada: " + alertId, ALERTS_ACTOR);
        publishAlertAttached(incident.getId(), alertId);
        if (incident.raiseSeverity(severity)) {
            addEntry(incident.getId(), EntryKind.STATUS_CHANGED,
                    "Severidad elevada de " + previousSeverity + " a " + severity, ALERTS_ACTOR);
            eventPublisher.publishEvent(new IncidentDomainEvents.SeverityChanged(
                    newEventId(), Instant.now(), incident.getId().toString(), previousSeverity, severity, ALERTS_ACTOR));
        }
        return new ReportAlertResult(incident.getId(), false);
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
        String who = (actor == null || actor.isBlank()) ? SYSTEM_ACTOR : actor.trim();
        if (next == IncidentStatus.ACKNOWLEDGED) {
            eventPublisher.publishEvent(new IncidentDomainEvents.Acknowledged(
                    newEventId(), Instant.now(), id.toString(), who));
        } else if (next == IncidentStatus.RESOLVED) {
            eventPublisher.publishEvent(new IncidentDomainEvents.Resolved(
                    newEventId(), Instant.now(), id.toString(), who));
        }
        return view(incident);
    }

    @Transactional
    public TimelineEntry addTimelineEntry(UUID incidentId, EntryKind kind, String message, String actor) {
        requireText(message, "message");
        if (kind == null) {
            throw new IllegalArgumentException("kind is required");
        }
        Incident incident = find(incidentId);
        incident.recordActivity();
        return addEntry(incidentId, kind, message.trim(), actor);
    }

    private void publishOpened(Incident incident) {
        eventPublisher.publishEvent(new IncidentDomainEvents.Opened(
                newEventId(), Instant.now(), incident.getId().toString(), incident.getTitle(),
                incident.getService(), incident.getSeverity()));
    }

    private void publishAlertAttached(UUID incidentId, String alertId) {
        eventPublisher.publishEvent(new IncidentDomainEvents.AlertAttached(
                newEventId(), Instant.now(), incidentId.toString(), alertId));
    }

    private static String newEventId() {
        return UUID.randomUUID().toString();
    }

    private Incident find(UUID id) {
        return incidents.findById(id).orElseThrow(() -> new IncidentNotFoundException(id));
    }

    private TimelineEntry addEntry(UUID incidentId, EntryKind kind, String message, String actor) {
        String who = (actor == null || actor.isBlank()) ? SYSTEM_ACTOR : actor.trim();
        return timeline.save(TimelineEntry.of(incidentId, kind, message, who));
    }

    private IncidentView view(Incident incident) {
        return new IncidentView(incident, timeline.findByIncidentIdOrderByCreatedAtAsc(incident.getId()));
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " is required");
        }
        return value.trim();
    }
}

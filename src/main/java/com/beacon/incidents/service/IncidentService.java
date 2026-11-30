package com.beacon.incidents.service;

import com.beacon.incidents.domain.EntryKind;
import com.beacon.incidents.domain.Incident;
import com.beacon.incidents.domain.IncidentNotFoundException;
import com.beacon.incidents.domain.IncidentStatus;
import com.beacon.incidents.domain.Postmortem;
import com.beacon.incidents.domain.PostmortemNotFoundException;
import com.beacon.incidents.domain.PostmortemOrigin;
import com.beacon.incidents.domain.Severity;
import com.beacon.incidents.domain.TimelineEntry;
import com.beacon.incidents.repository.IncidentRepository;
import com.beacon.incidents.repository.PostmortemRepository;
import com.beacon.incidents.repository.TimelineEntryRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.nio.charset.StandardCharsets;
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
    private static final int REPORT_LOCK_NAMESPACE = 0x1BEA;
    private static final Duration ACTIVE_INCIDENT_WINDOW = Duration.ofMinutes(30);
    private static final List<IncidentStatus> OPEN_STATUSES =
            List.of(IncidentStatus.TRIGGERED, IncidentStatus.ACKNOWLEDGED, IncidentStatus.MITIGATING);

    private final IncidentRepository incidents;
    private final TimelineEntryRepository timeline;
    private final PostmortemRepository postmortems;
    private final ApplicationEventPublisher publisher;

    public IncidentService(IncidentRepository incidents, TimelineEntryRepository timeline,
                           PostmortemRepository postmortems, ApplicationEventPublisher publisher) {
        this.incidents = incidents;
        this.timeline = timeline;
        this.postmortems = postmortems;
        this.publisher = publisher;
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
        publisher.publishEvent(new IncidentDomainEvents.Opened(
                UUID.randomUUID().toString(), Instant.now(), incident.getId().toString(),
                incident.getTitle(), incident.getService(), incident.getSeverity()));
        return view(incident);
    }

    @Transactional
    public ReportAlertResult reportAlert(String alertId, String title, String service,
                                         Severity severity, Instant receivedAt) {
        requireText(alertId, "alert_id");
        requireText(title, "title");
        requireText(service, "service");
        if (severity == null) {
            throw new IllegalArgumentException("severity is required");
        }
        String svc = service.trim();

        Optional<Incident> already = incidents.findByAlertId(alertId);
        if (already.isPresent()) {
            return new ReportAlertResult(already.get().getId(), false);
        }

        incidents.acquireTransactionLock(REPORT_LOCK_NAMESPACE, svc);

        already = incidents.findByAlertId(alertId);
        if (already.isPresent()) {
            return new ReportAlertResult(already.get().getId(), false);
        }

        Instant base = receivedAt == null ? Instant.now() : receivedAt;
        Optional<Incident> active = incidents
                .findFirstByServiceAndStatusInAndUpdatedAtGreaterThanEqualOrderByUpdatedAtDesc(
                        svc, OPEN_STATUSES, base.minus(ACTIVE_INCIDENT_WINDOW));

        if (active.isPresent()) {
            Incident incident = active.get();
            incident.attachAlert(alertId);
            incidents.save(incident);
            addEntry(incident.getId(), EntryKind.ALERT_ATTACHED,
                    "Alerta adjunta: " + title.trim(), SYSTEM_ACTOR);
            publisher.publishEvent(new IncidentDomainEvents.AlertAttached(
                    UUID.randomUUID().toString(), Instant.now(), incident.getId().toString(), alertId));
            return new ReportAlertResult(incident.getId(), false);
        }

        Incident incident = Incident.open(title.trim(), svc, severity);
        incident.attachAlert(alertId);
        incidents.save(incident);
        addEntry(incident.getId(), EntryKind.STATUS_CHANGED,
                "Incidente creado con severidad " + severity, SYSTEM_ACTOR);
        addEntry(incident.getId(), EntryKind.ALERT_ATTACHED,
                "Alerta adjunta: " + title.trim(), SYSTEM_ACTOR);
        publisher.publishEvent(new IncidentDomainEvents.Opened(
                UUID.randomUUID().toString(), Instant.now(), incident.getId().toString(),
                incident.getTitle(), incident.getService(), incident.getSeverity()));
        publisher.publishEvent(new IncidentDomainEvents.AlertAttached(
                UUID.randomUUID().toString(), Instant.now(), incident.getId().toString(), alertId));
        return new ReportAlertResult(incident.getId(), true);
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
        String who = normalizeActor(actor);
        if (next == IncidentStatus.ACKNOWLEDGED) {
            publisher.publishEvent(new IncidentDomainEvents.Acknowledged(
                    UUID.randomUUID().toString(), Instant.now(), id.toString(), who));
        } else if (next == IncidentStatus.RESOLVED) {
            publisher.publishEvent(new IncidentDomainEvents.Resolved(
                    UUID.randomUUID().toString(), Instant.now(), id.toString(), who));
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

    @Transactional(readOnly = true)
    public Postmortem getPostmortem(UUID incidentId) {
        requirePostmortemRepository();
        find(incidentId);
        return postmortems.findById(incidentId)
                .orElseThrow(() -> new PostmortemNotFoundException(incidentId));
    }

    @Transactional
    public Postmortem savePostmortem(UUID incidentId, String contentMarkdown,
                                     PostmortemOrigin origin, String actor) {
        requirePostmortemRepository();
        find(incidentId);
        validatePostmortem(contentMarkdown, origin);
        String who = normalizeActor(actor);
        Postmortem existing = postmortems.findById(incidentId).orElse(null);
        if (existing == null) {
            Postmortem created = Postmortem.draft(
                    incidentId, contentMarkdown.trim(), origin, who);
            Postmortem saved = postmortems.save(created);
            addEntry(incidentId,
                    origin == PostmortemOrigin.MCP ? EntryKind.MCP_ANALYSIS : EntryKind.NOTE,
                    origin == PostmortemOrigin.MCP
                            ? "Borrador de postmortem generado por MCP"
                            : "Borrador de postmortem creado",
                    who);
            return saved;
        }
        existing.update(contentMarkdown.trim(), origin, who);
        Postmortem saved = postmortems.save(existing);
        addEntry(incidentId,
                origin == PostmortemOrigin.MCP ? EntryKind.MCP_ANALYSIS : EntryKind.NOTE,
                origin == PostmortemOrigin.MCP
                        ? "Borrador de postmortem editado por MCP"
                        : "Borrador de postmortem editado",
                who);
        return saved;
    }

    @Transactional
    public PostmortemPublishResult publishPostmortem(UUID incidentId, String actor) {
        requirePostmortemRepository();
        Incident incident = find(incidentId);
        Postmortem postmortem = postmortems.findById(incidentId)
                .orElseThrow(() -> new PostmortemNotFoundException(incidentId));
        boolean firstPublish = postmortem.getStatus() != com.beacon.incidents.domain.PostmortemStatus.PUBLISHED;
        if (incident.getStatus() != IncidentStatus.RESOLVED
                && incident.getStatus() != IncidentStatus.POSTMORTEM) {
            throw new IllegalArgumentException(
                    "Postmortem can only be published for RESOLVED or POSTMORTEM incidents");
        }

        String who = normalizeActor(actor);
        if (firstPublish) {
            if (incident.getStatus() == IncidentStatus.RESOLVED) {
                incident.transitionTo(IncidentStatus.POSTMORTEM, who);
                addEntry(incidentId, EntryKind.STATUS_CHANGED,
                        "Estado: RESOLVED -> POSTMORTEM", who);
            }
            postmortem.publish(who);
            postmortems.save(postmortem);
            addEntry(incidentId, EntryKind.NOTE,
                    "Postmortem publicado", who);
        }
        return new PostmortemPublishResult(postmortem, incident);
    }

    @Transactional
    public IncidentView updateSeverity(UUID incidentId, Severity severity, String actor) {
        Incident incident = find(incidentId);
        Severity previous = incident.getSeverity();
        incident.updateSeverity(severity);
        String who = normalizeActor(actor);
        addEntry(incidentId, EntryKind.MCP_ANALYSIS,
                "Severidad cambiada a " + severity, who);
        if (previous != severity) {
            publisher.publishEvent(new IncidentDomainEvents.SeverityChanged(
                    UUID.randomUUID().toString(), Instant.now(), incidentId.toString(),
                    previous, severity, who));
        }
        return view(incident);
    }

    private Incident find(UUID id) {
        return incidents.findById(id).orElseThrow(() -> new IncidentNotFoundException(id));
    }

    private void requirePostmortemRepository() {
        if (postmortems == null) {
            throw new IllegalStateException("Postmortem repository is not configured");
        }
    }

    private TimelineEntry addEntry(UUID incidentId, EntryKind kind, String message, String actor) {
        String who = normalizeActor(actor);
        return timeline.save(TimelineEntry.of(incidentId, kind, message, who));
    }

    private static String normalizeActor(String actor) {
        return (actor == null || actor.isBlank()) ? SYSTEM_ACTOR : actor.trim();
    }

    private static void validatePostmortem(String contentMarkdown, PostmortemOrigin origin) {
        requireText(contentMarkdown, "content_markdown");
        if (origin == null) {
            throw new IllegalArgumentException("origin is required");
        }
        if (contentMarkdown.getBytes(StandardCharsets.UTF_8).length > 1024 * 1024) {
            throw new IllegalArgumentException("content_markdown exceeds 1 MiB");
        }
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

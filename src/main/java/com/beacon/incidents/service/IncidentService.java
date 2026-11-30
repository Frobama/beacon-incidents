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
import java.util.UUID;
import java.nio.charset.StandardCharsets;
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

    private final IncidentRepository incidents;
    private final TimelineEntryRepository timeline;
    private final PostmortemRepository postmortems;

    public IncidentService(IncidentRepository incidents, TimelineEntryRepository timeline,
                           PostmortemRepository postmortems) {
        this.incidents = incidents;
        this.timeline = timeline;
        this.postmortems = postmortems;
    }

    public IncidentService(IncidentRepository incidents, TimelineEntryRepository timeline) {
        this(incidents, timeline, null);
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
        incident.updateSeverity(severity);
        String who = normalizeActor(actor);
        addEntry(incidentId, EntryKind.MCP_ANALYSIS,
                "Severidad cambiada a " + severity, who);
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

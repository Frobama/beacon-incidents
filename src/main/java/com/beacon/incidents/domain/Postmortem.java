package com.beacon.incidents.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Entity
@Table(name = "postmortems")
public class Postmortem {

    @Id
    @Column(name = "incident_id", nullable = false)
    private UUID incidentId;

    @Version
    private Long version;

    @Column(name = "content_markdown", nullable = false, columnDefinition = "TEXT")
    private String contentMarkdown;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PostmortemStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PostmortemOrigin origin;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "updated_by", nullable = false, length = 100)
    private String updatedBy;

    protected Postmortem() {
        // requerido por JPA
    }

    public static Postmortem draft(UUID incidentId, String contentMarkdown,
                                   PostmortemOrigin origin, String actor) {
        Postmortem postmortem = new Postmortem();
        Instant now = now();
        postmortem.incidentId = incidentId;
        postmortem.contentMarkdown = contentMarkdown;
        postmortem.status = PostmortemStatus.DRAFT;
        postmortem.origin = origin;
        postmortem.createdAt = now;
        postmortem.updatedAt = now;
        postmortem.updatedBy = actor;
        return postmortem;
    }

    public void update(String contentMarkdown, PostmortemOrigin origin, String actor) {
        Instant now = now();
        this.contentMarkdown = contentMarkdown;
        this.origin = origin;
        this.updatedAt = now;
        this.updatedBy = actor;
    }

    public void publish(String actor) {
        if (status != PostmortemStatus.PUBLISHED) {
            Instant now = now();
            status = PostmortemStatus.PUBLISHED;
            publishedAt = now;
            updatedAt = now;
            updatedBy = actor;
        }
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public UUID getIncidentId() {
        return incidentId;
    }

    public String getContentMarkdown() {
        return contentMarkdown;
    }

    public PostmortemStatus getStatus() {
        return status;
    }

    public PostmortemOrigin getOrigin() {
        return origin;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }
}
package com.beacon.incidents.event;

import com.beacon.incidents.domain.Severity;
import java.time.Instant;
import java.util.UUID;

public record IncidentSeverityChangedEvent(UUID eventId, Instant occurredAt, UUID incidentId,
                                           Severity previous, Severity current, String changedBy) {
}

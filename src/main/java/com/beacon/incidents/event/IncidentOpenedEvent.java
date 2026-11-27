package com.beacon.incidents.event;

import com.beacon.incidents.domain.Severity;
import java.time.Instant;
import java.util.UUID;

public record IncidentOpenedEvent(UUID eventId, Instant occurredAt, UUID incidentId,
                                   String title, String service, Severity severity) {
}

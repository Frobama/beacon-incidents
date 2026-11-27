package com.beacon.incidents.event;

import java.time.Instant;
import java.util.UUID;

public record IncidentResolvedEvent(UUID eventId, Instant occurredAt,
                                    UUID incidentId, String resolvedBy) {
}

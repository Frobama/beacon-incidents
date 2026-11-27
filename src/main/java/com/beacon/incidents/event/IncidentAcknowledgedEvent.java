package com.beacon.incidents.event;

import java.time.Instant;
import java.util.UUID;

public record IncidentAcknowledgedEvent(UUID eventId, Instant occurredAt,
                                        UUID incidentId, String acknowledgedBy) {
}

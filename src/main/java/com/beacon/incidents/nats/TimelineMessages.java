package com.beacon.incidents.nats;

import com.beacon.events.v1.EscalationTriggered;
import com.beacon.events.v1.NotificationSent;
import com.beacon.incidents.domain.EntryKind;
import com.google.protobuf.InvalidProtocolBufferException;
import com.google.protobuf.util.JsonFormat;
import java.util.List;
import java.util.UUID;

/** Traduce los eventos de Notificaciones a una entrada de timeline. */
final class TimelineMessages {

    record Update(UUID incidentId, EntryKind kind, String message) {
    }

    private TimelineMessages() {
    }

    static Update parse(String subject, byte[] data) throws InvalidProtocolBufferException {
        return switch (subject) {
            case "escalation.triggered" -> escalation(data);
            case "notification.sent" -> notification(data);
            default -> throw new IllegalArgumentException("subject no soportado: " + subject);
        };
    }

    private static Update escalation(byte[] data) throws InvalidProtocolBufferException {
        EscalationTriggered.Builder builder = EscalationTriggered.newBuilder();
        JsonFormat.parser().ignoringUnknownFields().merge(new String(data, java.nio.charset.StandardCharsets.UTF_8), builder);
        EscalationTriggered event = builder.build();
        List<String> notified = event.getNotifiedUserIdsList();
        String who = notified.isEmpty() ? "sin destinatarios" : String.join(", ", notified);
        return new Update(
                incidentId(event.getIncidentId()),
                EntryKind.ESCALATED,
                "Escalado del nivel " + event.getFromLevel() + " al " + event.getToLevel()
                        + " (avisados: " + who + ")");
    }

    private static Update notification(byte[] data) throws InvalidProtocolBufferException {
        NotificationSent.Builder builder = NotificationSent.newBuilder();
        JsonFormat.parser().ignoringUnknownFields().merge(new String(data, java.nio.charset.StandardCharsets.UTF_8), builder);
        NotificationSent event = builder.build();
        return new Update(
                incidentId(event.getIncidentId()),
                EntryKind.NOTIFICATION_SENT,
                "Aviso a " + event.getUserId() + " por " + event.getChannel()
                        + (event.getSuccess() ? ": enviado" : ": fallido"));
    }

    private static UUID incidentId(String raw) {
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("incident_id inválido: " + raw, e);
        }
    }
}

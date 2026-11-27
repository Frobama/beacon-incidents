package com.beacon.incidents.nats;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.beacon.incidents.domain.EntryKind;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TimelineMessagesTest {

    private static byte[] json(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void traduceEscalamiento() throws Exception {
        UUID incidentId = UUID.randomUUID();
        var update = TimelineMessages.parse("escalation.triggered", json("""
                {"incidentId":"%s","fromLevel":1,"toLevel":2,"notifiedUserIds":["bruno"]}
                """.formatted(incidentId)));

        assertEquals(incidentId, update.incidentId());
        assertEquals(EntryKind.ESCALATED, update.kind());
        assertTrue(update.message().contains("nivel 1 al 2"));
        assertTrue(update.message().contains("bruno"));
    }

    @Test
    void traduceAvisoExitosoYFallido() throws Exception {
        UUID incidentId = UUID.randomUUID();
        var ok = TimelineMessages.parse("notification.sent", json("""
                {"incidentId":"%s","userId":"ana","channel":"log","success":true}
                """.formatted(incidentId)));
        assertEquals(EntryKind.NOTIFICATION_SENT, ok.kind());
        assertTrue(ok.message().contains("ana"));
        assertTrue(ok.message().contains("enviado"));

        var fail = TimelineMessages.parse("notification.sent", json("""
                {"incidentId":"%s","userId":"ana","channel":"discord","success":false}
                """.formatted(incidentId)));
        assertTrue(fail.message().contains("fallido"));
    }

    @Test
    void rechazaIncidentIdInvalido() {
        assertThrows(IllegalArgumentException.class, () -> TimelineMessages.parse(
                "notification.sent", json("{\"incidentId\":\"no-es-uuid\"}")));
    }

    @Test
    void rechazaJsonRoto() {
        assertThrows(Exception.class, () -> TimelineMessages.parse("escalation.triggered", json("{")));
    }

    @Test
    void rechazaSubjectDesconocido() {
        assertThrows(IllegalArgumentException.class,
                () -> TimelineMessages.parse("incident.opened", json("{}")));
    }
}

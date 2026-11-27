package com.beacon.incidents.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class IncidentTest {

    @Test
    void attachAlertEsIdempotenteYRefrescaLaActividad() {
        Incident incident = Incident.open("t", "checkout", Severity.MEDIUM);
        Instant antes = incident.getUpdatedAt();

        assertTrue(incident.attachAlert("a-1"));
        assertFalse(incident.attachAlert("a-1"));
        assertEquals(1, incident.getAlertIds().size());
        assertFalse(incident.getUpdatedAt().isBefore(antes));
    }

    @Test
    void attachAlertRechazaIdVacio() {
        Incident incident = Incident.open("t", "checkout", Severity.LOW);
        assertThrows(IllegalArgumentException.class, () -> incident.attachAlert(" "));
    }

    @Test
    void raiseSeveritySoloSube() {
        Incident incident = Incident.open("t", "checkout", Severity.HIGH);

        assertFalse(incident.raiseSeverity(Severity.MEDIUM));
        assertEquals(Severity.HIGH, incident.getSeverity());

        assertTrue(incident.raiseSeverity(Severity.CRITICAL));
        assertEquals(Severity.CRITICAL, incident.getSeverity());
    }

    @Test
    void raiseSeverityRechazaNulo() {
        Incident incident = Incident.open("t", "checkout", Severity.LOW);
        assertThrows(IllegalArgumentException.class, () -> incident.raiseSeverity(null));
    }
}

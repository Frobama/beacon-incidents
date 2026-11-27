package com.beacon.incidents.event;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.beacon.incidents.domain.Severity;
import com.beacon.incidents.nats.NatsLifecycle;
import io.nats.client.Connection;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class IncidentEventForwarderTest {

    private Connection connection;
    private IncidentEventForwarder forwarder;

    @BeforeEach
    void setUp() {
        connection = mock(Connection.class);
        NatsLifecycle nats = mock(NatsLifecycle.class);
        when(nats.connection()).thenReturn(connection);
        when(connection.getStatus()).thenReturn(Connection.Status.CONNECTED);
        forwarder = new IncidentEventForwarder(nats);
    }

    @Test
    void publicaElEventoEnJsonCanonico() {
        UUID incidentId = UUID.randomUUID();
        forwarder.onOpened(new IncidentOpenedEvent(UUID.randomUUID(), Instant.parse("2026-11-22T10:00:00Z"),
                incidentId, "Latencia", "checkout", Severity.HIGH));

        ArgumentCaptor<byte[]> payload = ArgumentCaptor.forClass(byte[].class);
        verify(connection).publish(eq("incident.opened"), payload.capture());
        String json = new String(payload.getValue()).replaceAll("\\s+", "");
        assertTrue(json.contains("\"incidentId\":\"" + incidentId + "\""));
        assertTrue(json.contains("\"service\":\"checkout\""));
        assertTrue(json.contains("\"severity\":\"SEVERITY_HIGH\""));
    }

    @Test
    void unFalloDeNatsNoSePropaga() {
        doThrow(new IllegalStateException("caído")).when(connection).publish(anyString(), any(byte[].class));

        assertDoesNotThrow(() -> forwarder.onResolved(
                new IncidentResolvedEvent(UUID.randomUUID(), Instant.now(), UUID.randomUUID(), "ana")));
    }
}

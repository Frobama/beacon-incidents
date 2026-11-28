package com.beacon.incidents.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.beacon.incidents.domain.Severity;
import com.beacon.incidents.service.IncidentDomainEvents;
import com.beacon.events.v1.IncidentAlertAttached;
import com.beacon.events.v1.IncidentOpened;
import com.google.protobuf.Message;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class NatsDomainEventListenerTest {

    @Test
    void openedDomainEventPublishesProtobufMessageOnCanonicalSubject() throws Exception {
        NatsEventBus eventBus = mock(NatsEventBus.class);
        NatsDomainEventListener listener = new NatsDomainEventListener(eventBus);
        IncidentDomainEvents.Opened event = new IncidentDomainEvents.Opened(
                "event-1", Instant.parse("2026-01-02T03:04:05Z"), "incident-1",
                "Database unavailable", "checkout", Severity.CRITICAL);

        listener.onIncidentOpened(event);

        ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
        verify(eventBus).publish(eq("incident.opened"), messageCaptor.capture());
        IncidentOpened message = assertInstanceOf(IncidentOpened.class, messageCaptor.getValue());
        assertEquals("event-1", message.getEventId());
        assertEquals("incident-1", message.getIncidentId());
        assertEquals("checkout", message.getService());
        assertEquals(com.beacon.common.v1.Severity.SEVERITY_CRITICAL, message.getSeverity());
    }

    @Test
    void alertAttachedDomainEventPublishesProtobufMessage() throws Exception {
        NatsEventBus eventBus = mock(NatsEventBus.class);
        NatsDomainEventListener listener = new NatsDomainEventListener(eventBus);
        IncidentDomainEvents.AlertAttached event = new IncidentDomainEvents.AlertAttached(
                "event-2", Instant.parse("2026-01-02T03:04:05Z"), "incident-1", "alert-123");

        listener.onIncidentAlertAttached(event);

        ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
        verify(eventBus).publish(eq("incident.alert_attached"), messageCaptor.capture());
        IncidentAlertAttached message = assertInstanceOf(IncidentAlertAttached.class, messageCaptor.getValue());
        assertEquals("event-2", message.getEventId());
        assertEquals("incident-1", message.getIncidentId());
        assertEquals("alert-123", message.getAlertId());
    }
}

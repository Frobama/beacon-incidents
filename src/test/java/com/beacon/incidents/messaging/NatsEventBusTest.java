package com.beacon.incidents.messaging;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.beacon.incidents.domain.EntryKind;
import com.beacon.incidents.service.IncidentService;
import com.beacon.events.v1.EscalationTriggered;
import com.beacon.events.v1.NotificationSent;
import com.google.protobuf.util.JsonFormat;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NatsEventBusTest {

    @Test
    void escalationEventIsAddedToIncidentTimeline() throws Exception {
        IncidentService incidentService = mock(IncidentService.class);
        NatsEventBus eventBus = new NatsEventBus("nats://localhost:4222", incidentService);
        UUID incidentId = UUID.randomUUID();
        String payload = JsonFormat.printer().print(EscalationTriggered.newBuilder()
                .setIncidentId(incidentId.toString())
                .setFromLevel(1)
                .setToLevel(2)
                .build());

        eventBus.handleIncoming("escalation.triggered", payload.getBytes(StandardCharsets.UTF_8));

        verify(incidentService).addTimelineEntry(incidentId, EntryKind.ESCALATED,
                "Escalated from level 1 to level 2", "notifications");
    }

    @Test
    void notificationEventIsAddedToIncidentTimeline() throws Exception {
        IncidentService incidentService = mock(IncidentService.class);
        NatsEventBus eventBus = new NatsEventBus("nats://localhost:4222", incidentService);
        UUID incidentId = UUID.randomUUID();
        String payload = JsonFormat.printer().print(NotificationSent.newBuilder()
                .setIncidentId(incidentId.toString())
                .setUserId("ana")
                .setChannel("slack")
                .setSuccess(true)
                .build());

        eventBus.handleIncoming("notification.sent", payload.getBytes(StandardCharsets.UTF_8));

        verify(incidentService).addTimelineEntry(incidentId, EntryKind.NOTIFICATION_SENT,
                "Notification to ana via slack succeeded", "notifications");
    }
}

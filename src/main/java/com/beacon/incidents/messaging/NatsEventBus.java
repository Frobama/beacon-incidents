package com.beacon.incidents.messaging;

import com.beacon.incidents.domain.EntryKind;
import com.beacon.incidents.domain.IncidentNotFoundException;
import com.beacon.incidents.service.IncidentService;
import com.beacon.events.v1.EscalationTriggered;
import com.beacon.events.v1.NotificationSent;
import com.google.protobuf.InvalidProtocolBufferException;
import com.google.protobuf.util.JsonFormat;
import io.nats.client.Connection;
import io.nats.client.Dispatcher;
import io.nats.client.Message;
import io.nats.client.Nats;
import io.nats.client.Options;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

@Component
public class NatsEventBus implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(NatsEventBus.class);
    private static final String QUEUE_GROUP = "incidents";

    private final String url;
    private final IncidentService incidents;
    private final ScheduledExecutorService connectionExecutor =
            Executors.newSingleThreadScheduledExecutor(task -> {
                Thread thread = new Thread(task, "incidents-nats-connection");
                thread.setDaemon(true);
                return thread;
            });
    private volatile Connection connection;
    private volatile boolean running;

    public NatsEventBus(@Value("${beacon.nats.url}") String url, IncidentService incidents) {
        this.url = url;
        this.incidents = incidents;
    }

    @Override
    public void start() {
        if (running) {
            return;
        }
        running = true;
        connectionExecutor.execute(this::connect);
    }

    private void connect() {
        if (!running || connection != null) {
            return;
        }
        Connection connected = null;
        try {
            connected = connectToNats();
            Dispatcher dispatcher = connected.createDispatcher(this::handleMessage);
            dispatcher.subscribe("escalation.triggered", QUEUE_GROUP);
            dispatcher.subscribe("notification.sent", QUEUE_GROUP);
            connection = connected;
            log.info("Connected to NATS at {}", url);
        } catch (IOException | RuntimeException e) {
            closeConnection(connected);
            if (running) {
                log.warn("Could not connect to NATS at {}; retrying in 5 seconds", url, e);
                connectionExecutor.schedule(this::connect, 5, TimeUnit.SECONDS);
            }
        }
    }

    private Connection connectToNats() throws IOException {
        try {
            return Nats.connect(new Options.Builder()
                    .server(url)
                    .maxReconnects(-1)
                    .build());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while connecting to NATS", e);
        }
    }

    public void publish(String subject, com.google.protobuf.Message event) throws IOException {
        Connection activeConnection = connection;
        if (activeConnection == null) {
            throw new IllegalStateException("NATS is not connected");
        }
        String json = JsonFormat.printer().omittingInsignificantWhitespace().print(event);
        activeConnection.publish(subject, json.getBytes(StandardCharsets.UTF_8));
    }

    void handleIncoming(String subject, byte[] payload) {
        try {
            String json = new String(payload, StandardCharsets.UTF_8);
            if ("escalation.triggered".equals(subject)) {
                EscalationTriggered.Builder event = EscalationTriggered.newBuilder();
                JsonFormat.parser().merge(json, event);
                UUID incidentId = UUID.fromString(event.getIncidentId());
                String message = "Escalated from level " + event.getFromLevel()
                        + " to level " + event.getToLevel();
                incidents.addTimelineEntry(incidentId, EntryKind.ESCALATED, message, "notifications");
            } else if ("notification.sent".equals(subject)) {
                NotificationSent.Builder event = NotificationSent.newBuilder();
                JsonFormat.parser().merge(json, event);
                UUID incidentId = UUID.fromString(event.getIncidentId());
                String result = event.getSuccess() ? "succeeded" : "failed";
                String message = "Notification to " + event.getUserId() + " via " + event.getChannel()
                        + " " + result;
                incidents.addTimelineEntry(incidentId, EntryKind.NOTIFICATION_SENT, message, "notifications");
            }
        } catch (IncidentNotFoundException e) {
            log.warn("Ignoring NATS event for unknown incident: {}", e.getMessage());
        } catch (InvalidProtocolBufferException | IllegalArgumentException e) {
            log.warn("Ignoring malformed NATS event on {}: {}", subject, e.getMessage());
        } catch (RuntimeException e) {
            log.error("Could not process NATS event on {}", subject, e);
        }
    }

    private void handleMessage(Message message) {
        handleIncoming(message.getSubject(), message.getData());
    }

    @Override
    public void stop() {
        running = false;
        connectionExecutor.shutdownNow();
        Connection activeConnection = connection;
        connection = null;
        closeConnection(activeConnection);
    }

    private static void closeConnection(Connection connection) {
        if (connection != null) {
            try {
                connection.close();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.warn("Interrupted while closing the NATS connection", e);
            }
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}

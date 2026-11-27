package com.beacon.incidents.nats;

import com.beacon.incidents.domain.IncidentNotFoundException;
import com.beacon.incidents.service.IncidentService;
import io.nats.client.Connection;
import io.nats.client.Dispatcher;
import io.nats.client.Message;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/** Deja en el timeline los avisos y escalamientos que publica Notificaciones. */
@Component
public class NatsTimelineConsumer implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(NatsTimelineConsumer.class);
    private static final String QUEUE_GROUP = "incidents";
    private static final String ACTOR = "notifications";

    private final NatsLifecycle nats;
    private final IncidentService incidents;

    private Dispatcher dispatcher;
    private volatile boolean running;

    public NatsTimelineConsumer(NatsLifecycle nats, IncidentService incidents) {
        this.nats = nats;
        this.incidents = incidents;
    }

    @Override
    public void start() {
        Connection connection = nats.connection();
        if (connection == null) {
            log.warn("sin NATS: no se consumen eventos de notificaciones");
            return;
        }
        dispatcher = connection.createDispatcher(this::handle);
        dispatcher.subscribe("escalation.triggered", QUEUE_GROUP);
        dispatcher.subscribe("notification.sent", QUEUE_GROUP);
        running = true;
        log.info("consumiendo escalation.triggered y notification.sent (queue {})", QUEUE_GROUP);
    }

    @Override
    public void stop() {
        Connection connection = nats.connection();
        if (connection != null && dispatcher != null) {
            connection.closeDispatcher(dispatcher);
        }
        dispatcher = null;
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        return 1; // después de NatsLifecycle (fase 0)
    }

    private void handle(Message message) {
        try {
            TimelineMessages.Update update = TimelineMessages.parse(message.getSubject(), message.getData());
            incidents.addTimelineEntry(update.incidentId(), update.kind(), update.message(), ACTOR);
        } catch (IncidentNotFoundException e) {
            log.warn("evento de un incidente inexistente: {}", e.getMessage());
        } catch (Exception e) {
            log.warn("evento descartado ({}): {}", message.getSubject(), e.toString());
        }
    }
}

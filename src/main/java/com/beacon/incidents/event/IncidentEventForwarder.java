package com.beacon.incidents.event;

import com.beacon.incidents.nats.NatsLifecycle;
import com.google.protobuf.Message;
import io.nats.client.Connection;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import com.google.protobuf.util.JsonFormat;

/**
 * Publica los eventos en NATS recién cuando la transacción hizo commit.
 * Si NATS falla, solo se loguea: el incidente ya está guardado y no se revierte.
 */
@Component
public class IncidentEventForwarder {

    private static final Logger log = LoggerFactory.getLogger(IncidentEventForwarder.class);

    private final NatsLifecycle nats;

    public IncidentEventForwarder(NatsLifecycle nats) {
        this.nats = nats;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOpened(IncidentOpenedEvent event) {
        publish("incident.opened", EventMapper.opened(event));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAcknowledged(IncidentAcknowledgedEvent event) {
        publish("incident.acknowledged", EventMapper.acknowledged(event));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onResolved(IncidentResolvedEvent event) {
        publish("incident.resolved", EventMapper.resolved(event));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onSeverityChanged(IncidentSeverityChangedEvent event) {
        publish("incident.severity_changed", EventMapper.severityChanged(event));
    }

    private void publish(String subject, Message message) {
        Connection connection = nats.connection();
        if (connection == null || connection.getStatus() == Connection.Status.CLOSED) {
            log.warn("NATS no disponible, se omite {}", subject);
            return;
        }
        try {
            byte[] payload = JsonFormat.printer().print(message).getBytes(StandardCharsets.UTF_8);
            connection.publish(subject, payload);
        } catch (Exception e) {
            log.warn("no se pudo publicar {}: {}", subject, e.toString());
        }
    }
}

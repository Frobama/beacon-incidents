package com.beacon.incidents.messaging;

import com.beacon.incidents.grpc.ProtoMapper;
import com.beacon.incidents.service.IncidentDomainEvents;
import com.beacon.events.v1.IncidentAcknowledged;
import com.beacon.events.v1.IncidentAlertAttached;
import com.beacon.events.v1.IncidentOpened;
import com.beacon.events.v1.IncidentResolved;
import com.beacon.events.v1.IncidentSeverityChanged;
import com.beacon.events.v1.RunbookApproved;
import com.beacon.events.v1.RunbookExecuted;
import com.beacon.events.v1.RunbookRejected;
import com.beacon.events.v1.RunbookRequested;
import com.google.protobuf.Timestamp;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class NatsDomainEventListener {

    private static final Logger log = LoggerFactory.getLogger(NatsDomainEventListener.class);

    private final NatsEventBus eventBus;

    public NatsDomainEventListener(NatsEventBus eventBus) {
        this.eventBus = eventBus;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onIncidentOpened(IncidentDomainEvents.Opened event) {
        IncidentOpened message = IncidentOpened.newBuilder()
                .setEventId(event.eventId())
                .setOccurredAt(toTimestamp(event.occurredAt()))
                .setIncidentId(event.incidentId())
                .setTitle(event.title())
                .setService(event.service())
                .setSeverity(ProtoMapper.severityToProto(event.severity()))
                .build();
        publish("incident.opened", message);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onIncidentAcknowledged(IncidentDomainEvents.Acknowledged event) {
        IncidentAcknowledged message = IncidentAcknowledged.newBuilder()
                .setEventId(event.eventId())
                .setOccurredAt(toTimestamp(event.occurredAt()))
                .setIncidentId(event.incidentId())
                .setAcknowledgedBy(event.acknowledgedBy())
                .build();
        publish("incident.acknowledged", message);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onIncidentResolved(IncidentDomainEvents.Resolved event) {
        IncidentResolved message = IncidentResolved.newBuilder()
                .setEventId(event.eventId())
                .setOccurredAt(toTimestamp(event.occurredAt()))
                .setIncidentId(event.incidentId())
                .setResolvedBy(event.resolvedBy())
                .build();
        publish("incident.resolved", message);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onIncidentAlertAttached(IncidentDomainEvents.AlertAttached event) {
        IncidentAlertAttached message = IncidentAlertAttached.newBuilder()
                .setEventId(event.eventId())
                .setOccurredAt(toTimestamp(event.occurredAt()))
                .setIncidentId(event.incidentId())
                .setAlertId(event.alertId())
                .build();
        publish("incident.alert_attached", message);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onIncidentSeverityChanged(IncidentDomainEvents.SeverityChanged event) {
        IncidentSeverityChanged message = IncidentSeverityChanged.newBuilder()
                .setEventId(event.eventId())
                .setOccurredAt(toTimestamp(event.occurredAt()))
                .setIncidentId(event.incidentId())
                .setPrevious(ProtoMapper.severityToProto(event.previous()))
                .setCurrent(ProtoMapper.severityToProto(event.current()))
                .setChangedBy(event.changedBy())
                .build();
        publish("incident.severity_changed", message);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRunbookRequested(IncidentDomainEvents.RunbookRequested event) {
        RunbookRequested message = RunbookRequested.newBuilder()
                .setEventId(event.eventId())
                .setOccurredAt(toTimestamp(event.occurredAt()))
                .setExecutionId(event.executionId())
                .setIncidentId(event.incidentId())
                .setRunbookId(event.runbookId())
                .setRisk(event.risk().name())
                .setRequestedBy(event.requestedBy())
                .putAllParams(event.params())
                .build();
        publish("runbook.requested", message);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRunbookApproved(IncidentDomainEvents.RunbookApproved event) {
        RunbookApproved message = RunbookApproved.newBuilder()
                .setEventId(event.eventId())
                .setOccurredAt(toTimestamp(event.occurredAt()))
                .setExecutionId(event.executionId())
                .setIncidentId(event.incidentId())
                .setApprovedBy(event.approvedBy())
                .build();
        publish("runbook.approved", message);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRunbookRejected(IncidentDomainEvents.RunbookRejected event) {
        RunbookRejected message = RunbookRejected.newBuilder()
                .setEventId(event.eventId())
                .setOccurredAt(toTimestamp(event.occurredAt()))
                .setExecutionId(event.executionId())
                .setIncidentId(event.incidentId())
                .setRejectedBy(event.rejectedBy())
                .setReason(event.reason())
                .build();
        publish("runbook.rejected", message);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRunbookExecuted(IncidentDomainEvents.RunbookExecuted event) {
        RunbookExecuted message = RunbookExecuted.newBuilder()
                .setEventId(event.eventId())
                .setOccurredAt(toTimestamp(event.occurredAt()))
                .setExecutionId(event.executionId())
                .setIncidentId(event.incidentId())
                .setRunbookId(event.runbookId())
                .setSuccess(event.success())
                .setResultSummary(event.resultSummary())
                .build();
        publish("runbook.executed", message);
    }

    private void publish(String subject, com.google.protobuf.Message event) {
        try {
            eventBus.publish(subject, event);
        } catch (IOException | IllegalStateException e) {
            log.error("Could not publish NATS event on {}; committed operation is unaffected", subject, e);
        }
    }

    private static Timestamp toTimestamp(java.time.Instant instant) {
        return Timestamp.newBuilder()
                .setSeconds(instant.getEpochSecond())
                .setNanos(instant.getNano())
                .build();
    }
}

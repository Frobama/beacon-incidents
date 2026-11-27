package com.beacon.incidents.event;

import com.beacon.incidents.grpc.ProtoMapper;
import com.google.protobuf.Message;

/** Traduce eventos de dominio a los mensajes de beacon.events.v1. */
final class EventMapper {

    private EventMapper() {
    }

    static Message opened(IncidentOpenedEvent e) {
        return com.beacon.events.v1.IncidentOpened.newBuilder()
                .setEventId(e.eventId().toString())
                .setOccurredAt(ProtoMapper.toTimestamp(e.occurredAt()))
                .setIncidentId(e.incidentId().toString())
                .setTitle(e.title())
                .setService(e.service())
                .setSeverity(ProtoMapper.severityToProto(e.severity()))
                .build();
    }

    static Message acknowledged(IncidentAcknowledgedEvent e) {
        return com.beacon.events.v1.IncidentAcknowledged.newBuilder()
                .setEventId(e.eventId().toString())
                .setOccurredAt(ProtoMapper.toTimestamp(e.occurredAt()))
                .setIncidentId(e.incidentId().toString())
                .setAcknowledgedBy(e.acknowledgedBy())
                .build();
    }

    static Message resolved(IncidentResolvedEvent e) {
        return com.beacon.events.v1.IncidentResolved.newBuilder()
                .setEventId(e.eventId().toString())
                .setOccurredAt(ProtoMapper.toTimestamp(e.occurredAt()))
                .setIncidentId(e.incidentId().toString())
                .setResolvedBy(e.resolvedBy())
                .build();
    }

    static Message severityChanged(IncidentSeverityChangedEvent e) {
        return com.beacon.events.v1.IncidentSeverityChanged.newBuilder()
                .setEventId(e.eventId().toString())
                .setOccurredAt(ProtoMapper.toTimestamp(e.occurredAt()))
                .setIncidentId(e.incidentId().toString())
                .setPrevious(ProtoMapper.severityToProto(e.previous()))
                .setCurrent(ProtoMapper.severityToProto(e.current()))
                .setChangedBy(e.changedBy())
                .build();
    }
}

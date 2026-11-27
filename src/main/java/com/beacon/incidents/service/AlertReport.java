package com.beacon.incidents.service;

import java.util.UUID;

/** Resultado de ReportAlert: a qué incidente fue y si se abrió uno nuevo. */
public record AlertReport(UUID incidentId, boolean created) {
}

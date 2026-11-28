package com.beacon.incidents.service;

import java.util.UUID;

public record ReportAlertResult(UUID incidentId, boolean incidentCreated) {
}

package com.beacon.incidents.domain;

import java.util.UUID;

public class RunbookExecutionNotFoundException extends RuntimeException {

    public RunbookExecutionNotFoundException(UUID id) {
        super("Runbook execution not found: " + id);
    }
}

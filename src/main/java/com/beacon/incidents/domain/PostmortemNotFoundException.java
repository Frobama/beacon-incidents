package com.beacon.incidents.domain;

import java.util.UUID;

public class PostmortemNotFoundException extends RuntimeException {

    public PostmortemNotFoundException(UUID incidentId) {
        super("Postmortem not found for incident " + incidentId);
    }
}
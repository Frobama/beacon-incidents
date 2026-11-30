package com.beacon.incidents.service;

import com.beacon.incidents.domain.Incident;
import com.beacon.incidents.domain.Postmortem;

public record PostmortemPublishResult(Postmortem postmortem, Incident incident) {
}
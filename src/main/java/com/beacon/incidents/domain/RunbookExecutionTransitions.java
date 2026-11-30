package com.beacon.incidents.domain;

import static com.beacon.incidents.domain.RunbookExecutionStatus.APPROVED;
import static com.beacon.incidents.domain.RunbookExecutionStatus.EXPIRED;
import static com.beacon.incidents.domain.RunbookExecutionStatus.FAILED;
import static com.beacon.incidents.domain.RunbookExecutionStatus.PENDING_APPROVAL;
import static com.beacon.incidents.domain.RunbookExecutionStatus.REJECTED;
import static com.beacon.incidents.domain.RunbookExecutionStatus.RUNNING;
import static com.beacon.incidents.domain.RunbookExecutionStatus.SUCCEEDED;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** Transiciones válidas del ciclo de vida de una ejecución de runbook. */
public final class RunbookExecutionTransitions {

    private static final Map<RunbookExecutionStatus, Set<RunbookExecutionStatus>> ALLOWED =
            new EnumMap<>(RunbookExecutionStatus.class);

    static {
        ALLOWED.put(PENDING_APPROVAL, EnumSet.of(APPROVED, REJECTED, EXPIRED));
        ALLOWED.put(APPROVED, EnumSet.of(RUNNING));
        ALLOWED.put(RUNNING, EnumSet.of(SUCCEEDED, FAILED));
        ALLOWED.put(SUCCEEDED, EnumSet.noneOf(RunbookExecutionStatus.class));
        ALLOWED.put(FAILED, EnumSet.noneOf(RunbookExecutionStatus.class));
        ALLOWED.put(REJECTED, EnumSet.noneOf(RunbookExecutionStatus.class));
        ALLOWED.put(EXPIRED, EnumSet.noneOf(RunbookExecutionStatus.class));
    }

    private RunbookExecutionTransitions() {
    }

    public static boolean isAllowed(RunbookExecutionStatus from, RunbookExecutionStatus to) {
        return ALLOWED.getOrDefault(from, Set.of()).contains(to);
    }

    public static void validate(RunbookExecutionStatus from, RunbookExecutionStatus to) {
        if (!isAllowed(from, to)) {
            throw new InvalidRunbookTransitionException(from, to);
        }
    }
}

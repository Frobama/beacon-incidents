package com.beacon.incidents.domain;

public class InvalidRunbookTransitionException extends RuntimeException {

    public InvalidRunbookTransitionException(RunbookExecutionStatus from, RunbookExecutionStatus to) {
        super("Invalid runbook transition: " + from + " -> " + to);
    }

    public InvalidRunbookTransitionException(String message) {
        super(message);
    }
}

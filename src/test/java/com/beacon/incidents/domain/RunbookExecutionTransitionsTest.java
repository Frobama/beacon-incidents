package com.beacon.incidents.domain;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RunbookExecutionTransitionsTest {

    @Test
    void pendingCanBeApprovedRejectedOrExpired() {
        assertTrue(RunbookExecutionTransitions.isAllowed(
                RunbookExecutionStatus.PENDING_APPROVAL, RunbookExecutionStatus.APPROVED));
        assertTrue(RunbookExecutionTransitions.isAllowed(
                RunbookExecutionStatus.PENDING_APPROVAL, RunbookExecutionStatus.REJECTED));
        assertTrue(RunbookExecutionTransitions.isAllowed(
                RunbookExecutionStatus.PENDING_APPROVAL, RunbookExecutionStatus.EXPIRED));
    }

    @Test
    void approvedOnlyGoesToRunning() {
        assertTrue(RunbookExecutionTransitions.isAllowed(
                RunbookExecutionStatus.APPROVED, RunbookExecutionStatus.RUNNING));
        assertFalse(RunbookExecutionTransitions.isAllowed(
                RunbookExecutionStatus.APPROVED, RunbookExecutionStatus.SUCCEEDED));
        assertFalse(RunbookExecutionTransitions.isAllowed(
                RunbookExecutionStatus.APPROVED, RunbookExecutionStatus.PENDING_APPROVAL));
    }

    @Test
    void runningOnlyGoesToSucceededOrFailed() {
        assertTrue(RunbookExecutionTransitions.isAllowed(
                RunbookExecutionStatus.RUNNING, RunbookExecutionStatus.SUCCEEDED));
        assertTrue(RunbookExecutionTransitions.isAllowed(
                RunbookExecutionStatus.RUNNING, RunbookExecutionStatus.FAILED));
        assertFalse(RunbookExecutionTransitions.isAllowed(
                RunbookExecutionStatus.RUNNING, RunbookExecutionStatus.APPROVED));
    }

    @Test
    void terminalStatesHaveNoOutgoingTransitions() {
        for (RunbookExecutionStatus terminal : new RunbookExecutionStatus[]{
                RunbookExecutionStatus.SUCCEEDED, RunbookExecutionStatus.FAILED,
                RunbookExecutionStatus.REJECTED, RunbookExecutionStatus.EXPIRED}) {
            for (RunbookExecutionStatus target : RunbookExecutionStatus.values()) {
                assertFalse(RunbookExecutionTransitions.isAllowed(terminal, target),
                        terminal + " -> " + target + " should not be allowed");
            }
        }
    }

    @Test
    void validateThrowsForInvalidTransition() {
        assertThrows(InvalidRunbookTransitionException.class, () ->
                RunbookExecutionTransitions.validate(
                        RunbookExecutionStatus.PENDING_APPROVAL, RunbookExecutionStatus.RUNNING));
    }

    @Test
    void entityCannotStartTwice() {
        RunbookExecution execution = RunbookExecution.request(
                java.util.UUID.randomUUID(), "restart_deployment",
                java.util.Map.of("namespace", "demo-apps", "deployment", "demo"),
                RunbookRisk.MEDIUM, "ana");
        execution.approve("bea", true);
        execution.start();
        assertThrows(InvalidRunbookTransitionException.class, execution::start);
    }

    @Test
    void entityRejectsSelfApprovalWhenFourEyesEnabled() {
        RunbookExecution execution = RunbookExecution.request(
                java.util.UUID.randomUUID(), "restart_deployment",
                java.util.Map.of("namespace", "demo-apps", "deployment", "demo"),
                RunbookRisk.MEDIUM, "ana");
        assertThrows(InvalidRunbookTransitionException.class,
                () -> execution.approve("ana", true));
    }

    @Test
    void entityAllowsSelfApprovalWhenFourEyesDisabled() {
        RunbookExecution execution = RunbookExecution.request(
                java.util.UUID.randomUUID(), "restart_deployment",
                java.util.Map.of("namespace", "demo-apps", "deployment", "demo"),
                RunbookRisk.MEDIUM, "ana");
        execution.approve("ana", false);
        org.junit.jupiter.api.Assertions.assertEquals(
                RunbookExecutionStatus.APPROVED, execution.getStatus());
    }
}

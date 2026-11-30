package com.beacon.incidents.domain;

/**
 * Ciclo de vida de una ejecución:
 * PENDING_APPROVAL -> APPROVED -> RUNNING -> SUCCEEDED | FAILED.
 * También puede terminar REJECTED o EXPIRED.
 */
public enum RunbookExecutionStatus {
    PENDING_APPROVAL,
    APPROVED,
    RUNNING,
    SUCCEEDED,
    FAILED,
    REJECTED,
    EXPIRED
}

package com.beacon.incidents.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Marca como EXPIRED las ejecuciones de runbook pendientes de aprobación que
 * superaron el plazo configurado. Una ejecución expirada ya no se puede aprobar.
 */
@Component
public class RunbookExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(RunbookExpiryJob.class);

    private final RunbookExecutionService runbooks;

    public RunbookExpiryJob(RunbookExecutionService runbooks) {
        this.runbooks = runbooks;
    }

    @Scheduled(fixedDelayString = "${beacon.runbooks.expire-check-interval-ms:60000}",
            initialDelayString = "${beacon.runbooks.expire-check-interval-ms:60000}")
    public void expirePending() {
        try {
            int expired = runbooks.expireDue();
            if (expired > 0) {
                log.info("Expired {} pending runbook execution(s)", expired);
            }
        } catch (RuntimeException e) {
            log.error("Could not expire pending runbook executions", e);
        }
    }
}

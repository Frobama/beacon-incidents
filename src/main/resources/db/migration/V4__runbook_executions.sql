CREATE TABLE runbook_executions (
    id             UUID         PRIMARY KEY,
    version        BIGINT       NOT NULL,
    incident_id    UUID         NOT NULL REFERENCES incidents (id) ON DELETE CASCADE,
    runbook_id     VARCHAR(64)  NOT NULL,
    risk           VARCHAR(20)  NOT NULL,
    status         VARCHAR(30)  NOT NULL,
    requested_by   VARCHAR(100) NOT NULL,
    approved_by    VARCHAR(100),
    rejected_by    VARCHAR(100),
    reason         VARCHAR(1000),
    result_summary VARCHAR(2000),
    workload_key   VARCHAR(255) NOT NULL,
    requested_at   TIMESTAMPTZ  NOT NULL,
    approved_at    TIMESTAMPTZ,
    started_at     TIMESTAMPTZ,
    finished_at    TIMESTAMPTZ,
    updated_at     TIMESTAMPTZ  NOT NULL
);

CREATE INDEX idx_runbook_executions_incident ON runbook_executions (incident_id, requested_at DESC);
CREATE INDEX idx_runbook_executions_status   ON runbook_executions (status);
CREATE INDEX idx_runbook_executions_workload ON runbook_executions (workload_key, status);

CREATE TABLE runbook_execution_params (
    execution_id UUID         NOT NULL REFERENCES runbook_executions (id) ON DELETE CASCADE,
    param_key    VARCHAR(100) NOT NULL,
    param_value  VARCHAR(500) NOT NULL,
    PRIMARY KEY (execution_id, param_key)
);

CREATE TABLE postmortems (
    incident_id      UUID         PRIMARY KEY REFERENCES incidents (id) ON DELETE CASCADE,
    version          BIGINT       NOT NULL,
    content_markdown TEXT         NOT NULL,
    status           VARCHAR(20)  NOT NULL,
    origin           VARCHAR(20)  NOT NULL,
    created_at       TIMESTAMPTZ  NOT NULL,
    updated_at       TIMESTAMPTZ  NOT NULL,
    published_at     TIMESTAMPTZ,
    updated_by       VARCHAR(100) NOT NULL
);

CREATE INDEX idx_postmortems_status ON postmortems (status);

-- Business analysis and test management drafts. Each stage keeps one living document per project that the
-- tester comments on, the model revises, and the tester approves before the next stage can start.
CREATE TABLE workflow_doc (
    project_id  UUID NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    stage       VARCHAR(16) NOT NULL,
    version     INTEGER NOT NULL,
    content     TEXT NOT NULL,
    status      VARCHAR(16) NOT NULL,
    based_on    INTEGER,
    updated_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    approved_at TIMESTAMP WITH TIME ZONE,
    PRIMARY KEY (project_id, stage)
);

CREATE TABLE workflow_comment (
    id              UUID PRIMARY KEY,
    project_id      UUID NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    stage           VARCHAR(16) NOT NULL,
    target_id       VARCHAR(32),
    body            TEXT NOT NULL,
    status          VARCHAR(16) NOT NULL,
    resolution      TEXT,
    applied_version INTEGER,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_workflow_comment ON workflow_comment (project_id, stage, created_at);

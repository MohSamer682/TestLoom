-- Every recorded result, kept as a test log (CTFL 1.4.3) so reports can show trends, flaky tests and durations.
-- test_case keeps the latest result; this table keeps all of them.
CREATE TABLE test_execution (
    id             UUID PRIMARY KEY,
    project_id     UUID NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    test_case_code VARCHAR(16) NOT NULL,
    status         VARCHAR(16) NOT NULL,
    actual_result  TEXT NOT NULL,
    duration_ms    BIGINT,
    attempts       INTEGER NOT NULL,
    flaky          BOOLEAN NOT NULL,
    build          VARCHAR(80),
    environment    VARCHAR(80),
    source         VARCHAR(24) NOT NULL,
    executed_at    TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_execution_project ON test_execution (project_id, executed_at);

-- Defect reports (CTFL 5.5): what failed, where, how bad, and where it is in its life cycle.
CREATE TABLE defect (
    id             UUID PRIMARY KEY,
    project_id     UUID NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    seq            INTEGER NOT NULL,
    code           VARCHAR(16) NOT NULL,
    title          VARCHAR(200) NOT NULL,
    description    TEXT NOT NULL,
    test_case_code VARCHAR(16),
    severity       VARCHAR(16) NOT NULL,
    priority       VARCHAR(16) NOT NULL,
    status         VARCHAR(16) NOT NULL,
    steps          TEXT NOT NULL,
    expected       TEXT NOT NULL,
    actual         TEXT NOT NULL,
    build          VARCHAR(80),
    environment    VARCHAR(80),
    created_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    UNIQUE (project_id, code)
);
CREATE INDEX idx_defect_project ON defect (project_id);

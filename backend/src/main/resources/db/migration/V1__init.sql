-- TestLoom schema. Lists that are always read whole (steps, codes, files) are JSON in TEXT columns.

CREATE TABLE app_user (
    id            UUID PRIMARY KEY,
    email         VARCHAR(254) NOT NULL UNIQUE,
    display_name  VARCHAR(120) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE provider_key (
    id          UUID PRIMARY KEY,
    owner_id    UUID NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    label       VARCHAR(80) NOT NULL,
    provider    VARCHAR(32) NOT NULL,
    base_url    VARCHAR(500),
    model       VARCHAR(120) NOT NULL,
    secret      TEXT NOT NULL,
    last4       VARCHAR(4) NOT NULL,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_provider_key_owner ON provider_key (owner_id);

CREATE TABLE project (
    id          UUID PRIMARY KEY,
    owner_id    UUID NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    name        VARCHAR(120) NOT NULL,
    description VARCHAR(300) NOT NULL,
    sut_notes   TEXT NOT NULL,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_project_owner ON project (owner_id);

CREATE TABLE source_document (
    id          UUID PRIMARY KEY,
    project_id  UUID NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    filename    VARCHAR(255) NOT NULL,
    kind        VARCHAR(32) NOT NULL,
    content     TEXT NOT NULL,
    char_count  INTEGER NOT NULL,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_document_project ON source_document (project_id);

CREATE TABLE requirement (
    id                     UUID PRIMARY KEY,
    project_id             UUID NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    seq                    INTEGER NOT NULL,
    code                   VARCHAR(16) NOT NULL,
    title                  VARCHAR(200) NOT NULL,
    statement              TEXT NOT NULL,
    type                   VARCHAR(32) NOT NULL,
    quality_characteristic VARCHAR(40),
    feature                VARCHAR(120) NOT NULL,
    priority               VARCHAR(16) NOT NULL,
    priority_rationale     TEXT NOT NULL,
    source_ref             VARCHAR(200) NOT NULL,
    acceptance_criteria    TEXT NOT NULL,
    status                 VARCHAR(16) NOT NULL,
    UNIQUE (project_id, code)
);
CREATE INDEX idx_requirement_project ON requirement (project_id);

CREATE TABLE finding (
    id               UUID PRIMARY KEY,
    project_id       UUID NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    requirement_code VARCHAR(16),
    category         VARCHAR(32) NOT NULL,
    severity         VARCHAR(16) NOT NULL,
    description      TEXT NOT NULL,
    suggestion       TEXT NOT NULL
);
CREATE INDEX idx_finding_project ON finding (project_id);

CREATE TABLE test_condition (
    id               UUID PRIMARY KEY,
    project_id       UUID NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    requirement_code VARCHAR(16) NOT NULL,
    seq              INTEGER NOT NULL,
    code             VARCHAR(16) NOT NULL,
    description      TEXT NOT NULL,
    technique        VARCHAR(40) NOT NULL,
    rationale        TEXT NOT NULL,
    UNIQUE (project_id, code)
);
CREATE INDEX idx_condition_project ON test_condition (project_id);

CREATE TABLE coverage_item (
    id           UUID PRIMARY KEY,
    project_id   UUID NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    condition_id UUID NOT NULL REFERENCES test_condition (id) ON DELETE CASCADE,
    seq          INTEGER NOT NULL,
    code         VARCHAR(16) NOT NULL,
    kind         VARCHAR(32) NOT NULL,
    description  TEXT NOT NULL,
    test_data    TEXT NOT NULL,
    expected     TEXT NOT NULL,
    UNIQUE (project_id, code)
);
CREATE INDEX idx_item_project ON coverage_item (project_id);
CREATE INDEX idx_item_condition ON coverage_item (condition_id);

CREATE TABLE test_suite (
    id          UUID PRIMARY KEY,
    project_id  UUID NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    name        VARCHAR(120) NOT NULL,
    description VARCHAR(300) NOT NULL,
    UNIQUE (project_id, name)
);
CREATE INDEX idx_suite_project ON test_suite (project_id);

CREATE TABLE test_case (
    id                   UUID PRIMARY KEY,
    project_id           UUID NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    suite_id             UUID NOT NULL REFERENCES test_suite (id) ON DELETE CASCADE,
    seq                  INTEGER NOT NULL,
    code                 VARCHAR(16) NOT NULL,
    title                VARCHAR(200) NOT NULL,
    objective            TEXT NOT NULL,
    preconditions        TEXT NOT NULL,
    steps                TEXT NOT NULL,
    priority             VARCHAR(16) NOT NULL,
    polarity             VARCHAR(16) NOT NULL,
    technique            VARCHAR(40) NOT NULL,
    requirement_codes    TEXT NOT NULL,
    coverage_item_codes  TEXT NOT NULL,
    automation_candidate BOOLEAN NOT NULL,
    automation_rationale TEXT NOT NULL,
    status               VARCHAR(16) NOT NULL,
    UNIQUE (project_id, code)
);
CREATE INDEX idx_case_project ON test_case (project_id);
CREATE INDEX idx_case_suite ON test_case (suite_id);

CREATE TABLE automation_bundle (
    id              UUID PRIMARY KEY,
    project_id      UUID NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    framework       VARCHAR(32) NOT NULL,
    files           TEXT NOT NULL,
    automated_codes TEXT NOT NULL,
    warnings        TEXT NOT NULL,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_bundle_project ON automation_bundle (project_id);

CREATE TABLE pipeline_run (
    id              UUID PRIMARY KEY,
    project_id      UUID NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    provider_key_id UUID NOT NULL,
    kind            VARCHAR(32) NOT NULL,
    framework       VARCHAR(32),
    replace_data    BOOLEAN NOT NULL,
    status          VARCHAR(16) NOT NULL,
    error           TEXT,
    started_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    finished_at     TIMESTAMP WITH TIME ZONE
);
CREATE INDEX idx_run_project ON pipeline_run (project_id, started_at);

CREATE TABLE run_stage (
    id            UUID PRIMARY KEY,
    run_id        UUID NOT NULL REFERENCES pipeline_run (id) ON DELETE CASCADE,
    position      INTEGER NOT NULL,
    name          VARCHAR(32) NOT NULL,
    status        VARCHAR(16) NOT NULL,
    detail        VARCHAR(300) NOT NULL,
    input_tokens  INTEGER NOT NULL,
    output_tokens INTEGER NOT NULL
);
CREATE INDEX idx_stage_run ON run_stage (run_id);

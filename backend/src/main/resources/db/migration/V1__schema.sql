CREATE TABLE queues (
    id                        UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name                      VARCHAR(100) NOT NULL UNIQUE,
    queue_type                VARCHAR(20)  NOT NULL
        CHECK (queue_type IN ('SPECIALIST', 'GENERALIST', 'FRAUD', 'UNFUNDED', 'EXCEPTION', 'STANDARD')),
    priority                  INT          NOT NULL CHECK (priority > 0), -- 1 is highest
    status                    VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE'
        CHECK (status IN ('ACTIVE', 'INACTIVE', 'EXPIRED')),
    effective_start_at        TIMESTAMPTZ,
    effective_end_at          TIMESTAMPTZ,
    max_depth_threshold       INT          NOT NULL CHECK (max_depth_threshold > 0),
    allowed_agent_geographies TEXT[]       NOT NULL,
    required_skills           TEXT[]       NOT NULL DEFAULT '{}',
    is_relaxable              BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at                TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at                TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by                VARCHAR(100) NOT NULL DEFAULT 'system',
    CHECK (effective_end_at > effective_start_at)
);

CREATE TABLE routing_rules (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    queue_id           UUID REFERENCES queues (id),
    name               VARCHAR(200) NOT NULL,
    evaluation_order   INT          NOT NULL CHECK (evaluation_order > 0),
    is_active          BOOLEAN      NOT NULL DEFAULT TRUE,
    is_protected       BOOLEAN      NOT NULL DEFAULT FALSE,
    krules_definition  JSONB        NOT NULL,
    effective_start_at TIMESTAMPTZ,
    effective_end_at   TIMESTAMPTZ,
    deleted_at         TIMESTAMPTZ,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by         VARCHAR(100) NOT NULL DEFAULT 'system',
    CHECK (queue_id IS NOT NULL OR is_protected),
    CHECK (effective_end_at > effective_start_at)
);
CREATE UNIQUE INDEX ux_routing_rules_active_order
    ON routing_rules (evaluation_order) WHERE is_active AND deleted_at IS NULL;

CREATE TABLE agents (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    agent_code       VARCHAR(50)  NOT NULL UNIQUE,
    full_name        VARCHAR(200) NOT NULL,
    geography        VARCHAR(50)  NOT NULL,
    certified_skills TEXT[]       NOT NULL DEFAULT '{}',
    is_active        BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by       VARCHAR(100) NOT NULL DEFAULT 'system'
);

CREATE TABLE applications (
    application_id   VARCHAR(50) PRIMARY KEY,
    state            VARCHAR(2),
    app_status       VARCHAR(50)  NOT NULL,
    open_tasks       TEXT[]       NOT NULL,
    loan_amount      NUMERIC(14, 2),
    customer_country VARCHAR(50),
    raw_payload      JSONB        NOT NULL,
    last_synced_at   TIMESTAMPTZ  NOT NULL,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by       VARCHAR(100) NOT NULL DEFAULT 'system'
);

CREATE TABLE queue_assignments (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    application_id    VARCHAR(50)  NOT NULL REFERENCES applications (application_id),
    queue_id          UUID         NOT NULL REFERENCES queues (id),
    assignment_status VARCHAR(20)  NOT NULL DEFAULT 'READY'
        CHECK (assignment_status IN ('READY', 'IN_PROGRESS', 'COMPLETED')),
    assigned_agent_id UUID REFERENCES agents (id),
    matched_rule_id   UUID REFERENCES routing_rules (id), -- null means fallback
    is_skill_relaxed  BOOLEAN      NOT NULL DEFAULT FALSE,
    assigned_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version           INT          NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by        VARCHAR(100) NOT NULL DEFAULT 'system',
    CHECK (assignment_status <> 'READY' OR assigned_agent_id IS NULL),
    CHECK (assignment_status <> 'IN_PROGRESS' OR assigned_agent_id IS NOT NULL)
);
CREATE UNIQUE INDEX ux_queue_assignments_active
    ON queue_assignments (application_id) WHERE assignment_status <> 'COMPLETED';
CREATE INDEX ix_queue_assignments_pull
    ON queue_assignments (queue_id, assignment_status, assigned_at);

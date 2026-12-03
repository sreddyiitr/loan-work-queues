-- Generalists: cross-trained agents who may take relaxed income and residence work
UPDATE queues SET required_skills = '{STIPULATIONS_GENERALIST}' WHERE name = 'GENERAL_STIPULATIONS_QUEUE';
UPDATE agents SET certified_skills = array_append(certified_skills, 'STIPULATIONS_GENERALIST'), updated_at = now()
WHERE agent_code IN ('AG-USC-3', 'AG-USE-3', 'AG-USE-5', 'AG-USW-4', 'AG-LAT-4', 'AG-APC-4')
  AND NOT 'STIPULATIONS_GENERALIST' = ANY (certified_skills);

-- Set when a rebalance moves an item, cleared when routing moves it again
ALTER TABLE queue_assignments ADD COLUMN rebalanced_at TIMESTAMPTZ;

CREATE TABLE skill_relaxation_policies (
    id                       UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    source_queue_id          UUID         NOT NULL REFERENCES queues (id),
    target_fallback_queue_id UUID         NOT NULL REFERENCES queues (id),
    allowed_geographies      TEXT[]       NOT NULL,
    trigger_depth_threshold  INT          NOT NULL CHECK (trigger_depth_threshold > 0),
    is_active                BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at               TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at               TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by               VARCHAR(100) NOT NULL DEFAULT 'system',
    updated_by               VARCHAR(100) NOT NULL DEFAULT 'system',
    CHECK (source_queue_id <> target_fallback_queue_id)
);
CREATE UNIQUE INDEX ux_relaxation_policy_active_source
    ON skill_relaxation_policies (source_queue_id) WHERE is_active;
INSERT INTO skill_relaxation_policies
    (source_queue_id, target_fallback_queue_id, allowed_geographies, trigger_depth_threshold)
SELECT s.id, t.id, '{US_CENTRAL,US_EAST,US_WEST,LATAM_NEARSHORE,APAC_OPS}', p.trigger
FROM (VALUES ('PROOF_OF_INCOME_QUEUE', 40), ('PROOF_OF_RESIDENCE_QUEUE', 25)) AS p (source, trigger)
JOIN queues s ON s.name = p.source
JOIN queues t ON t.name = 'GENERAL_STIPULATIONS_QUEUE';

-- Queues are null only for a LEAST_LOADED run that moved nothing
CREATE TABLE rebalance_audit_logs (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    run_id          UUID         NOT NULL,
    source_queue_id UUID REFERENCES queues (id),
    target_queue_id UUID REFERENCES queues (id),
    strategy        VARCHAR(30)  NOT NULL
        CHECK (strategy IN ('SKILL_RELAXATION', 'OVERFLOW_SPILLOVER', 'LEAST_LOADED', 'MANUAL_TRANSFER')),
    moved_count     INT          NOT NULL CHECK (moved_count >= 0),
    triggered_by    VARCHAR(100) NOT NULL,
    notes           VARCHAR(500),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by      VARCHAR(100) NOT NULL DEFAULT 'system'
);
CREATE INDEX ix_rebalance_audit_logs_created_at ON rebalance_audit_logs (created_at DESC);

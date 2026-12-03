ALTER TABLE queues
    ADD COLUMN is_system  BOOLEAN      NOT NULL DEFAULT FALSE, -- seeded: cannot be renamed or deleted
    ADD COLUMN updated_by VARCHAR(100) NOT NULL DEFAULT 'system';
UPDATE queues SET is_system = TRUE WHERE created_by = 'system';
UPDATE queues SET required_skills = '{GENERAL_OPS}'
WHERE name LIKE 'APPROVED%' OR name IN ('UNFUNDED_DISPOSITION_QUEUE', 'DEFAULT_EXCEPTION_QUEUE');

ALTER TABLE queue_assignments
    ADD COLUMN completed_at     TIMESTAMPTZ,
    ADD COLUMN last_released_by UUID REFERENCES agents (id),
    ADD COLUMN updated_by       VARCHAR(100) NOT NULL DEFAULT 'system';
UPDATE queue_assignments SET completed_at = updated_at WHERE assignment_status = 'COMPLETED';
ALTER TABLE queue_assignments
    ADD CHECK ((assignment_status = 'COMPLETED') = (completed_at IS NOT NULL));
CREATE UNIQUE INDEX ux_queue_assignments_one_item_per_agent
    ON queue_assignments (assigned_agent_id) WHERE assignment_status = 'IN_PROGRESS';

-- When routing data last changed, as opposed to when it was last fetched
ALTER TABLE applications ADD COLUMN facts_changed_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp();
UPDATE applications SET facts_changed_at = created_at;

-- Who may work what, by skill and geography. Queue status and dates are checked when work is pulled.
CREATE VIEW agent_queue_eligibility AS
SELECT a.id AS agent_id, q.id AS queue_id
FROM agents a
JOIN queues q ON q.required_skills <@ a.certified_skills AND a.geography = ANY (q.allowed_agent_geographies)
WHERE a.is_active;

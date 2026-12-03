-- Locked rules cannot be changed or deleted. Protected rules are locked and also cannot be preceded.
ALTER TABLE routing_rules ADD COLUMN is_locked BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE routing_rules SET is_locked = TRUE
WHERE is_protected OR (created_by = 'system' AND name = 'Funding: outbound call');
ALTER TABLE routing_rules ADD CHECK (is_locked OR NOT is_protected);

ALTER TABLE routing_rules ADD COLUMN updated_by VARCHAR(100);
UPDATE routing_rules SET updated_by = created_by;
ALTER TABLE routing_rules ALTER COLUMN updated_by SET NOT NULL, ALTER COLUMN updated_by SET DEFAULT 'system';

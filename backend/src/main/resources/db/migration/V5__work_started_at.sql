-- When the current agent pulled the item; tells whether data changed while they held it
ALTER TABLE queue_assignments ADD COLUMN started_at TIMESTAMPTZ;

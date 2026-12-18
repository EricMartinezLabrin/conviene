ALTER TABLE market.staff ADD COLUMN deleted_at bigint;
ALTER TABLE market.staff ADD CONSTRAINT staff_deleted_inactive CHECK (deleted_at IS NULL OR NOT active);

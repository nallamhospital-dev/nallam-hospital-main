-- Suppliers reuse batch numbers. A batch is the item, its number and its expiry (K09 §3): with only
-- item + number, expired stock joined a good batch and could be sold. expiry_key stands in for "no
-- expiry", because a unique key never matches NULLs.
ALTER TABLE batches
  ADD COLUMN expiry_key DATE GENERATED ALWAYS AS (COALESCE(expiry_date, DATE '9999-12-31')) VIRTUAL,
  ADD CONSTRAINT uk_batches_item_no_expiry UNIQUE (item_id, batch_no, expiry_key),
  DROP INDEX uk_batches_item_no;

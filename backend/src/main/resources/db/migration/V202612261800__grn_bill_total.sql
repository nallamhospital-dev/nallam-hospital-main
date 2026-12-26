-- The total printed on the supplier's bill, when the store types it, and how far it is from what the
-- entered lines come to. It only marks the bill; it never stops stock (owner, 2026-12-26).
ALTER TABLE grns
  ADD COLUMN bill_total DECIMAL(14, 2) NULL AFTER total,
  ADD COLUMN bill_diff  DECIMAL(14, 2) NULL AFTER bill_total;

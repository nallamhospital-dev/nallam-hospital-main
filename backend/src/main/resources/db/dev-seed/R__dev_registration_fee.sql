-- Staging only (D-043): a test registration fee of ₹100 so the Phase 4 flow can be tried. The real
-- amount is not agreed (Q-10); production ships without this row, so no fee is taken there.
INSERT IGNORE INTO settings (setting_key, module, value) VALUES
  ('op.registrationFee', 'op', CAST('"100"' AS JSON));

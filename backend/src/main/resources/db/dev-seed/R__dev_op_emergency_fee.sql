-- Staging only: the demo's emergency consultation fee (K05 §3, ₹600). The amount is not agreed;
-- production ships without this row and charges an emergency the doctor's new-visit fee.
INSERT IGNORE INTO settings (setting_key, module, value) VALUES
  ('op.emergencyFee', 'op', CAST('"600"' AS JSON));

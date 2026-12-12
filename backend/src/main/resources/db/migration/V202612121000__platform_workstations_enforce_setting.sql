-- Workstation lock (P-9) becomes the Owner's switch on Settings → Workstations instead of a
-- deployment property. Off by default: no counter computer is registered yet (D-024).
INSERT INTO settings (setting_key, module, value) VALUES
  ('workstations.enforce', 'platform', CAST('false' AS JSON));

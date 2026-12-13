-- How many browsers one user may stay signed in on at the same time (D-046). The Owner sets it in
-- Settings → Security, 1 to 5. It starts at 1: a new sign-in ends the old one, as before.

INSERT INTO settings (setting_key, module, value) VALUES
  ('security.maxSessionsPerUser', 'platform', CAST('1' AS JSON));

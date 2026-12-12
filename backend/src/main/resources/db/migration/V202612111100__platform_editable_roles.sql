-- Roles made by the Super Admin from responsibilities (D-027, 01-platform §19).
-- Roles are never deleted (the audit history keeps their names); they are switched off.
ALTER TABLE roles
  ADD COLUMN active         BOOLEAN     NOT NULL DEFAULT TRUE,
  ADD COLUMN needs_two_step BOOLEAN     NOT NULL DEFAULT FALSE,
  ADD COLUMN locked         BOOLEAN     NOT NULL DEFAULT FALSE,
  ADD COLUMN name_key       VARCHAR(60) NULL;

-- Two-step for Owner and Admin was a fixed list (security.mfa.requiredRoles); it is now a tick per role.
UPDATE roles SET locked = TRUE, needs_two_step = TRUE WHERE code = 'SUPER_ADMIN';
UPDATE roles SET needs_two_step = TRUE WHERE code = 'ADMIN';

-- "Pharmacy" and " pharmacy " are the same name (R-2): the service stores the normalised form here.
UPDATE roles SET name_key = LOWER(TRIM(name));
ALTER TABLE roles
  MODIFY COLUMN name_key VARCHAR(60) NOT NULL,
  ADD CONSTRAINT uk_roles_name_key UNIQUE (name_key);

-- Managing roles is a Super Admin-only responsibility (R-6).
INSERT INTO permissions (code, group_name, description)
VALUES ('roles.manage', 'Platform', 'Create and edit roles and choose their responsibilities');
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = 'roles.manage' WHERE r.code = 'SUPER_ADMIN';

-- Licence: how many accounts may be active at once (P-1, R-9).
INSERT INTO settings (setting_key, module, value) VALUES
  ('users.maxAccounts', 'platform', CAST('10' AS JSON));

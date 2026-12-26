-- D-059: billing staff collect money, so they run their own cash shift like reception and pharmacy.
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = 'shift.own'
WHERE r.code = 'BILLING'
  AND NOT EXISTS (SELECT 1 FROM role_permissions x WHERE x.role_id = r.id AND x.permission_id = p.id);

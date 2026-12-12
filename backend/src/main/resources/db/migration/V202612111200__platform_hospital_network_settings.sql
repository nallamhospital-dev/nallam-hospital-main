-- Settings → Hospital and Hospital Network Access (01-platform §16, K15 §1). Defaults are the demo's
-- wording; address, phone, GSTIN and licence numbers stay blank until the hospital gives them.
INSERT INTO settings (setting_key, module, value) VALUES
  ('hospital.name', 'platform', JSON_QUOTE('Nallam Hospital')),
  ('hospital.tagline', 'platform', JSON_QUOTE('Hospital Management System')),
  ('hospital.city', 'platform', JSON_QUOTE('Hosur, Tamil Nadu')),
  ('hospital.bannerTitle', 'platform', JSON_QUOTE('Hospital Management System')),
  ('hospital.bannerSubtitle', 'platform',
    JSON_QUOTE('Billing, pharmacy, lab, services and medical records — connected, controlled and reconciled every shift.')),
  ('hospital.address', 'platform', JSON_QUOTE('')),
  ('hospital.phone', 'platform', JSON_QUOTE('')),
  ('hospital.gstin', 'platform', JSON_QUOTE('')),
  ('hospital.drugLicence', 'platform', JSON_QUOTE('')),
  ('hospital.establishmentRegNo', 'platform', JSON_QUOTE('')),
  -- Were application properties until now; the Owner switches them on the Settings screen.
  ('network.restrictStaff', 'platform', CAST('true' AS JSON)),
  ('network.ownerAnywhere', 'platform', CAST('true' AS JSON));

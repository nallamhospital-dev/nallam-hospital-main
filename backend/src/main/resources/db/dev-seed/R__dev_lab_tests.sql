-- Test environments only (D-062): the demo's 13 lab tests, so billing can be tried. Prices and
-- ranges are samples and not safe for patients; production starts with an empty list that the
-- hospital's lab doctor fills. Rows already there are never touched.
INSERT IGNORE INTO tariff (code, name, category, charge_group, rate) VALUES
  ('CBC', 'Complete Blood Count', 'LAB', 'LAB', 350),
  ('LFT', 'Liver Function Test', 'LAB', 'LAB', 650),
  ('RFT', 'Renal Function Test', 'LAB', 'LAB', 550),
  ('FBS', 'Blood Sugar - Fasting', 'LAB', 'LAB', 80),
  ('PPBS', 'Blood Sugar - Post Prandial', 'LAB', 'LAB', 80),
  ('HBA1C', 'HbA1c', 'LAB', 'LAB', 550),
  ('LIPID', 'Lipid Profile', 'LAB', 'LAB', 600),
  ('THYROID', 'Thyroid Profile (T3, T4, TSH)', 'LAB', 'LAB', 700),
  ('URINE', 'Urine Routine Examination', 'LAB', 'LAB', 150),
  ('NS1', 'Dengue NS1 Antigen', 'LAB', 'LAB', 600),
  ('WIDAL', 'Widal Test', 'LAB', 'LAB', 250),
  ('CRP', 'C-Reactive Protein', 'LAB', 'LAB', 450),
  ('HIV', 'HIV 1 & 2 Antibody (rapid)', 'LAB', 'LAB', 500);

INSERT IGNORE INTO lab_tests (tariff_id, department, sample_type, container, tat_hours, rx_required,
  consent_required, confidential, notifiable, updated_at)
SELECT t.id, s.dept, s.sample, s.tube, s.tat, s.rx, s.rx, s.rx, s.notify, NOW(3) FROM tariff t JOIN (
  SELECT 'CBC' code, 'Haematology' dept, 'Blood (EDTA)' sample, 'EDTA' tube, 4 tat, 0 rx, NULL notify
  UNION ALL SELECT 'LFT', 'Biochemistry', 'Blood (Plain)', 'PLAIN', 6, 0, NULL
  UNION ALL SELECT 'RFT', 'Biochemistry', 'Blood (Plain)', 'PLAIN', 6, 0, NULL
  UNION ALL SELECT 'FBS', 'Biochemistry', 'Blood (Fluoride)', 'FLUORIDE', 2, 0, NULL
  UNION ALL SELECT 'PPBS', 'Biochemistry', 'Blood (Fluoride), after food', 'FLUORIDE', 2, 0, NULL
  UNION ALL SELECT 'HBA1C', 'Biochemistry', 'Blood (EDTA)', 'EDTA', 6, 0, NULL
  UNION ALL SELECT 'LIPID', 'Biochemistry', 'Blood (Plain)', 'PLAIN', 6, 0, NULL
  UNION ALL SELECT 'THYROID', 'Immunoassay', 'Blood (Plain)', 'PLAIN', 8, 0, NULL
  UNION ALL SELECT 'URINE', 'Clinical Pathology', 'Urine (random)', 'URINE', 2, 0, NULL
  UNION ALL SELECT 'NS1', 'Serology', 'Blood (Plain)', 'PLAIN', 1, 0, 'IDSP'
  UNION ALL SELECT 'WIDAL', 'Serology', 'Blood (Plain)', 'PLAIN', 3, 0, NULL
  UNION ALL SELECT 'CRP', 'Immunoassay', 'Blood (Plain)', 'PLAIN', 3, 0, NULL
  UNION ALL SELECT 'HIV', 'Serology', 'Blood (Plain)', 'PLAIN', 2, 1, NULL
) s ON s.code = t.code WHERE t.category = 'LAB';

INSERT INTO lab_test_parameters
  (tariff_id, sort_order, name, kind, unit, low, high, crit_low, crit_high, expected)
SELECT t.id, s.n, s.name, IF(s.expected IS NULL, 'NUM', 'TEXT'), s.unit, s.low, s.high, s.cl, s.ch,
  s.expected
FROM tariff t JOIN lab_tests l ON l.tariff_id = t.id JOIN (
  SELECT 'CBC' code, 1 n, 'Haemoglobin' name, 'g/dL' unit, 12 low, 17 high, 7 cl, 20 ch, NULL expected
  UNION ALL SELECT 'CBC', 2, 'Total WBC', 'cells/cumm', 4000, 11000, 2000, 30000, NULL
  UNION ALL SELECT 'CBC', 3, 'Platelets', 'lakh/cumm', 1.5, 4.5, 0.5, 10, NULL
  UNION ALL SELECT 'CBC', 4, 'RBC', 'million/cumm', 4.2, 5.9, NULL, NULL, NULL
  UNION ALL SELECT 'CBC', 5, 'PCV', '%', 36, 50, NULL, NULL, NULL
  UNION ALL SELECT 'CBC', 6, 'Neutrophils', '%', 40, 75, NULL, NULL, NULL
  UNION ALL SELECT 'CBC', 7, 'Lymphocytes', '%', 20, 45, NULL, NULL, NULL
  UNION ALL SELECT 'LFT', 1, 'Total bilirubin', 'mg/dL', 0.2, 1.2, NULL, NULL, NULL
  UNION ALL SELECT 'LFT', 2, 'Direct bilirubin', 'mg/dL', 0, 0.3, NULL, NULL, NULL
  UNION ALL SELECT 'LFT', 3, 'SGOT', 'U/L', 5, 40, NULL, NULL, NULL
  UNION ALL SELECT 'LFT', 4, 'SGPT', 'U/L', 7, 56, NULL, NULL, NULL
  UNION ALL SELECT 'LFT', 5, 'ALP', 'U/L', 44, 147, NULL, NULL, NULL
  UNION ALL SELECT 'LFT', 6, 'Total protein', 'g/dL', 6, 8.3, NULL, NULL, NULL
  UNION ALL SELECT 'LFT', 7, 'Albumin', 'g/dL', 3.5, 5, NULL, NULL, NULL
  UNION ALL SELECT 'RFT', 1, 'Urea', 'mg/dL', 15, 40, NULL, NULL, NULL
  UNION ALL SELECT 'RFT', 2, 'Creatinine', 'mg/dL', 0.6, 1.3, NULL, 5, NULL
  UNION ALL SELECT 'RFT', 3, 'Uric acid', 'mg/dL', 3.4, 7, NULL, NULL, NULL
  UNION ALL SELECT 'RFT', 4, 'Sodium', 'mmol/L', 135, 145, 120, 160, NULL
  UNION ALL SELECT 'RFT', 5, 'Potassium', 'mmol/L', 3.5, 5.1, 2.5, 6.5, NULL
  UNION ALL SELECT 'FBS', 1, 'Glucose', 'mg/dL', 70, 100, 40, 400, NULL
  UNION ALL SELECT 'PPBS', 1, 'Glucose', 'mg/dL', 70, 140, 40, 400, NULL
  UNION ALL SELECT 'HBA1C', 1, 'HbA1c', '%', 4, 5.6, NULL, NULL, NULL
  UNION ALL SELECT 'HBA1C', 2, 'Estimated average glucose', 'mg/dL', 68, 114, NULL, NULL, NULL
  UNION ALL SELECT 'LIPID', 1, 'Total cholesterol', 'mg/dL', 0, 200, NULL, NULL, NULL
  UNION ALL SELECT 'LIPID', 2, 'Triglycerides', 'mg/dL', 0, 150, NULL, NULL, NULL
  UNION ALL SELECT 'LIPID', 3, 'HDL', 'mg/dL', 40, 60, NULL, NULL, NULL
  UNION ALL SELECT 'LIPID', 4, 'LDL', 'mg/dL', 0, 100, NULL, NULL, NULL
  UNION ALL SELECT 'LIPID', 5, 'VLDL', 'mg/dL', 5, 40, NULL, NULL, NULL
  UNION ALL SELECT 'THYROID', 1, 'T3', 'ng/mL', 0.8, 2, NULL, NULL, NULL
  UNION ALL SELECT 'THYROID', 2, 'T4', 'µg/dL', 5.1, 14.1, NULL, NULL, NULL
  UNION ALL SELECT 'THYROID', 3, 'TSH', 'µIU/mL', 0.27, 4.2, NULL, NULL, NULL
  UNION ALL SELECT 'URINE', 1, 'Colour', NULL, NULL, NULL, NULL, NULL, 'Pale yellow'
  UNION ALL SELECT 'URINE', 2, 'Appearance', NULL, NULL, NULL, NULL, NULL, 'Clear'
  UNION ALL SELECT 'URINE', 3, 'pH', NULL, 4.6, 8, NULL, NULL, NULL
  UNION ALL SELECT 'URINE', 4, 'Sugar', NULL, NULL, NULL, NULL, NULL, 'Nil'
  UNION ALL SELECT 'URINE', 5, 'Albumin', NULL, NULL, NULL, NULL, NULL, 'Nil'
  UNION ALL SELECT 'URINE', 6, 'Pus cells', '/hpf', 0, 5, NULL, NULL, NULL
  UNION ALL SELECT 'URINE', 7, 'RBCs', '/hpf', 0, 2, NULL, NULL, NULL
  UNION ALL SELECT 'NS1', 1, 'Dengue NS1 antigen', NULL, NULL, NULL, NULL, NULL, 'Negative'
  UNION ALL SELECT 'WIDAL', 1, 'S. typhi O', NULL, NULL, NULL, NULL, NULL, '< 1:80'
  UNION ALL SELECT 'WIDAL', 2, 'S. typhi H', NULL, NULL, NULL, NULL, NULL, '< 1:80'
  UNION ALL SELECT 'CRP', 1, 'CRP', 'mg/L', 0, 6, NULL, NULL, NULL
  UNION ALL SELECT 'HIV', 1, 'HIV 1 & 2 antibody', NULL, NULL, NULL, NULL, NULL, 'Non-reactive'
) s ON s.code = t.code
WHERE l.updated_by IS NULL AND t.id NOT IN (SELECT p.tariff_id FROM lab_test_parameters p);

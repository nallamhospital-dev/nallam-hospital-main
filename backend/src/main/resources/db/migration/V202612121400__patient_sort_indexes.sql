-- The Patients list sorts by any column the demo sorts by (docs/ai/08 rule 2: every ORDER BY
-- column has an index). Patient ID, name, mobile and registration time are indexed already.
CREATE INDEX ix_patients_dob ON patients (dob);
CREATE INDEX ix_patients_address ON patients (address);

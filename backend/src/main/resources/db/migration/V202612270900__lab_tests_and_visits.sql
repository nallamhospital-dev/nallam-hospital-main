-- Phase 7 Lab, Part 1 (docs/modules/07-lab.md, D-062): the Lab Test list and the lab visit (SID).

-- A lab test is a price-list row (category LAB) plus these details.
CREATE TABLE lab_tests (
  tariff_id        BIGINT       NOT NULL,
  department       VARCHAR(40)  NOT NULL,
  sample_type      VARCHAR(40)  NOT NULL,
  container        VARCHAR(12)  NOT NULL,
  tat_hours        INT          NOT NULL,
  method           VARCHAR(120) NULL,
  report_note      VARCHAR(255) NULL,
  rx_required      BOOLEAN      NOT NULL DEFAULT FALSE,
  consent_required BOOLEAN      NOT NULL DEFAULT FALSE,
  confidential     BOOLEAN      NOT NULL DEFAULT FALSE,
  notifiable       VARCHAR(8)   NULL,
  version          INT          NOT NULL DEFAULT 1,
  updated_at       DATETIME(3)  NOT NULL,
  -- Null only for sample rows of a test environment.
  updated_by       BIGINT       NULL,
  CONSTRAINT pk_lab_tests PRIMARY KEY (tariff_id),
  CONSTRAINT fk_lab_tests_tariff FOREIGN KEY (tariff_id) REFERENCES tariff (id),
  CONSTRAINT fk_lab_tests_updated_by FOREIGN KEY (updated_by) REFERENCES users (id),
  CONSTRAINT ck_lab_tests_container CHECK (container IN ('EDTA', 'PLAIN', 'FLUORIDE', 'URINE')),
  CONSTRAINT ck_lab_tests_tat CHECK (tat_hours BETWEEN 1 AND 720),
  CONSTRAINT ck_lab_tests_notifiable CHECK (notifiable IN ('TB', 'IDSP'))
);

-- The rows of the report as they are now; old formats live in lab_test_versions.
CREATE TABLE lab_test_parameters (
  id         BIGINT         NOT NULL AUTO_INCREMENT,
  tariff_id  BIGINT         NOT NULL,
  sort_order INT            NOT NULL,
  name       VARCHAR(80)    NOT NULL,
  kind       VARCHAR(4)     NOT NULL,
  unit       VARCHAR(24)    NULL,
  low        DECIMAL(14, 4) NULL,
  high       DECIMAL(14, 4) NULL,
  crit_low   DECIMAL(14, 4) NULL,
  crit_high  DECIMAL(14, 4) NULL,
  expected   VARCHAR(80)    NULL,
  CONSTRAINT pk_lab_test_parameters PRIMARY KEY (id),
  CONSTRAINT uk_lab_test_parameters_order UNIQUE (tariff_id, sort_order),
  CONSTRAINT fk_lab_test_parameters_test FOREIGN KEY (tariff_id) REFERENCES lab_tests (tariff_id),
  CONSTRAINT ck_lab_test_parameters_kind CHECK (
    (kind = 'NUM' AND low IS NOT NULL AND high IS NOT NULL AND low <= high)
    OR (kind = 'TEXT' AND expected IS NOT NULL))
);

CREATE TABLE lab_parameter_ranges (
  id            BIGINT         NOT NULL AUTO_INCREMENT,
  parameter_id  BIGINT         NOT NULL,
  sort_order    INT            NOT NULL,
  label         VARCHAR(40)    NOT NULL,
  sex           VARCHAR(3)     NOT NULL,
  age_from_days INT            NOT NULL DEFAULT 0,
  age_to_days   INT            NULL,
  pregnant      BOOLEAN        NOT NULL DEFAULT FALSE,
  low           DECIMAL(14, 4) NOT NULL,
  high          DECIMAL(14, 4) NOT NULL,
  crit_low      DECIMAL(14, 4) NULL,
  crit_high     DECIMAL(14, 4) NULL,
  CONSTRAINT pk_lab_parameter_ranges PRIMARY KEY (id),
  CONSTRAINT uk_lab_parameter_ranges_order UNIQUE (parameter_id, sort_order),
  CONSTRAINT fk_lab_parameter_ranges_parameter FOREIGN KEY (parameter_id)
    REFERENCES lab_test_parameters (id) ON DELETE CASCADE,
  CONSTRAINT ck_lab_parameter_ranges_sex CHECK (sex IN ('ANY', 'M', 'F')),
  CONSTRAINT ck_lab_parameter_ranges_limits CHECK (low <= high)
);

-- Every saved version in full, so a report can always be shown as it was given.
CREATE TABLE lab_test_versions (
  id         BIGINT       NOT NULL AUTO_INCREMENT,
  tariff_id  BIGINT       NOT NULL,
  version    INT          NOT NULL,
  snapshot   JSON         NOT NULL,
  changes    JSON         NOT NULL,
  reason     VARCHAR(200) NOT NULL,
  changed_at DATETIME(3)  NOT NULL,
  changed_by BIGINT       NOT NULL,
  CONSTRAINT pk_lab_test_versions PRIMARY KEY (id),
  CONSTRAINT uk_lab_test_versions UNIQUE (tariff_id, version),
  CONSTRAINT fk_lab_test_versions_test FOREIGN KEY (tariff_id) REFERENCES lab_tests (tariff_id),
  CONSTRAINT fk_lab_test_versions_changed_by FOREIGN KEY (changed_by) REFERENCES users (id)
);

-- An outside prescription is attached before the bill is saved; the row ties it to its patient.
CREATE TABLE lab_prescriptions (
  file_id     BIGINT      NOT NULL,
  patient_id  BIGINT      NOT NULL,
  uploaded_at DATETIME(3) NOT NULL,
  uploaded_by BIGINT      NOT NULL,
  CONSTRAINT pk_lab_prescriptions PRIMARY KEY (file_id),
  CONSTRAINT fk_lab_prescriptions_file FOREIGN KEY (file_id) REFERENCES files (id),
  CONSTRAINT fk_lab_prescriptions_patient FOREIGN KEY (patient_id) REFERENCES patients (id),
  CONSTRAINT fk_lab_prescriptions_uploaded_by FOREIGN KEY (uploaded_by) REFERENCES users (id)
);

-- One lab visit per bill with lab tests: one SID, however many tests (LMS §10).
CREATE TABLE lab_visits (
  id                 BIGINT       NOT NULL AUTO_INCREMENT,
  sid                VARCHAR(12)  NOT NULL,
  token              VARCHAR(12)  NOT NULL,
  -- Null is kept for ward orders (Phase 8), which have no bill of their own.
  bill_id            BIGINT       NULL,
  patient_id         BIGINT       NOT NULL,
  came_by            VARCHAR(8)   NOT NULL,
  doctor_id          BIGINT       NULL,
  priority           VARCHAR(8)   NOT NULL,
  clinical_notes     VARCHAR(300) NULL,
  rx_file_id         BIGINT       NULL,
  consent_needed     BOOLEAN      NOT NULL,
  consent_counsellor VARCHAR(100) NULL,
  consent_at         DATETIME(3)  NULL,
  consent_by         BIGINT       NULL,
  pregnant           BOOLEAN      NULL,
  report_due_at      DATETIME(3)  NOT NULL,
  status             VARCHAR(12)  NOT NULL,
  business_date      DATE         NOT NULL,
  created_at         DATETIME(3)  NOT NULL,
  created_by         BIGINT       NOT NULL,
  version            INT          NOT NULL DEFAULT 0,
  CONSTRAINT pk_lab_visits PRIMARY KEY (id),
  CONSTRAINT uk_lab_visits_sid UNIQUE (sid),
  CONSTRAINT uk_lab_visits_token UNIQUE (business_date, token),
  CONSTRAINT uk_lab_visits_bill UNIQUE (bill_id),
  CONSTRAINT fk_lab_visits_bill FOREIGN KEY (bill_id) REFERENCES bills (id),
  CONSTRAINT fk_lab_visits_patient FOREIGN KEY (patient_id) REFERENCES patients (id),
  CONSTRAINT fk_lab_visits_doctor FOREIGN KEY (doctor_id) REFERENCES doctors (id),
  CONSTRAINT fk_lab_visits_rx_file FOREIGN KEY (rx_file_id) REFERENCES files (id),
  CONSTRAINT fk_lab_visits_consent_by FOREIGN KEY (consent_by) REFERENCES users (id),
  CONSTRAINT fk_lab_visits_created_by FOREIGN KEY (created_by) REFERENCES users (id),
  CONSTRAINT fk_lab_visits_business_date FOREIGN KEY (business_date) REFERENCES business_days (business_date),
  CONSTRAINT ck_lab_visits_came_by CHECK (came_by IN ('DOCTOR', 'OUTSIDE', 'SELF')),
  CONSTRAINT ck_lab_visits_priority CHECK (priority IN ('ROUTINE', 'URGENT', 'STAT')),
  CONSTRAINT ck_lab_visits_status CHECK (status IN ('OPEN', 'CANCELLED')),
  CONSTRAINT ck_lab_visits_consent CHECK ((consent_at IS NULL) = (consent_counsellor IS NULL)
    AND (consent_at IS NULL) = (consent_by IS NULL))
);
CREATE INDEX ix_lab_visits_status ON lab_visits (status, business_date);
CREATE INDEX ix_lab_visits_patient ON lab_visits (patient_id, id);

-- One tube: the tests that share a container and a sample type.
CREATE TABLE lab_samples (
  id           BIGINT      NOT NULL AUTO_INCREMENT,
  lab_visit_id BIGINT      NOT NULL,
  tube_code    VARCHAR(16) NOT NULL,
  container    VARCHAR(12) NOT NULL,
  sample_type  VARCHAR(40) NOT NULL,
  CONSTRAINT pk_lab_samples PRIMARY KEY (id),
  CONSTRAINT uk_lab_samples_code UNIQUE (tube_code),
  CONSTRAINT fk_lab_samples_visit FOREIGN KEY (lab_visit_id) REFERENCES lab_visits (id)
);

CREATE TABLE lab_sample_orders (
  sample_id     BIGINT NOT NULL,
  order_item_id BIGINT NOT NULL,
  CONSTRAINT pk_lab_sample_orders PRIMARY KEY (sample_id, order_item_id),
  CONSTRAINT fk_lab_sample_orders_sample FOREIGN KEY (sample_id) REFERENCES lab_samples (id),
  CONSTRAINT fk_lab_sample_orders_item FOREIGN KEY (order_item_id) REFERENCES order_items (id)
);

ALTER TABLE orders DROP CHECK ck_orders_priority;
ALTER TABLE orders ADD CONSTRAINT ck_orders_priority CHECK (priority IN ('ROUTINE', 'URGENT', 'STAT'));

INSERT INTO settings (setting_key, module, value) VALUES
  ('lab.reportKeepDays', 'lab', CAST('15' AS JSON));

-- Phone photos of a prescription are often above 5 MB (LMS §9.1); a value the owner chose stays.
UPDATE settings SET value = CAST('8' AS JSON)
WHERE setting_key = 'files.maxSizeMB' AND value = CAST('5' AS JSON);

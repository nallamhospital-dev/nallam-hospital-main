-- Phase 6 (D-052): OP visits with tokens, queues and case sheets (K05), and the pharmacy counter
-- with sales, returns, cancellations and the daily stock count (K10). Money and stock still move
-- only through the common payments and stock ledgers.

CREATE TABLE op_visits (
  id              BIGINT         NOT NULL AUTO_INCREMENT,
  patient_id      BIGINT         NOT NULL,
  doctor_id       BIGINT         NOT NULL,
  department_id   BIGINT         NOT NULL,
  business_date   DATE           NOT NULL,
  token_no        INT            NOT NULL,
  token           VARCHAR(10)    NOT NULL,
  -- Skipping a patient moves this back; the queue is read in this order after emergencies.
  queue_order     INT            NOT NULL,
  visit_type      VARCHAR(10)    NOT NULL,
  emergency       BOOLEAN        NOT NULL DEFAULT FALSE,
  fee             DECIMAL(12, 2) NOT NULL,
  bill_id         BIGINT         NULL,
  status          VARCHAR(16)    NOT NULL,
  skips           INT            NOT NULL DEFAULT 0,
  vitals          JSON           NULL,
  vitals_by       BIGINT         NULL,
  vitals_at       DATETIME(3)    NULL,
  called_at       DATETIME(3)    NULL,
  completed_at    DATETIME(3)    NULL,
  cancel_reason   VARCHAR(200)   NULL,
  admit_reason    VARCHAR(200)   NULL,
  sheet_prints    INT            NOT NULL DEFAULT 0,
  created_at      DATETIME(3)    NOT NULL,
  created_by      BIGINT         NOT NULL,
  version         INT            NOT NULL DEFAULT 0,
  CONSTRAINT pk_op_visits PRIMARY KEY (id),
  CONSTRAINT uk_op_visits_token UNIQUE (doctor_id, business_date, token_no),
  CONSTRAINT fk_op_visits_patient FOREIGN KEY (patient_id) REFERENCES patients (id),
  CONSTRAINT fk_op_visits_doctor FOREIGN KEY (doctor_id) REFERENCES doctors (id),
  CONSTRAINT fk_op_visits_department FOREIGN KEY (department_id) REFERENCES departments (id),
  CONSTRAINT fk_op_visits_business_date FOREIGN KEY (business_date) REFERENCES business_days (business_date),
  CONSTRAINT fk_op_visits_bill FOREIGN KEY (bill_id) REFERENCES bills (id),
  CONSTRAINT fk_op_visits_vitals_by FOREIGN KEY (vitals_by) REFERENCES users (id),
  CONSTRAINT fk_op_visits_created_by FOREIGN KEY (created_by) REFERENCES users (id),
  CONSTRAINT ck_op_visits_type CHECK (visit_type IN ('NEW', 'REVISIT', 'FOLLOW_UP', 'EMERGENCY')),
  CONSTRAINT ck_op_visits_status CHECK (status IN ('WAITING', 'VITALS_DONE', 'IN_CONSULTATION',
    'COMPLETED', 'REFERRED_IP', 'NO_SHOW', 'CANCELLED')),
  CONSTRAINT ck_op_visits_fee CHECK (fee >= 0)
);
CREATE INDEX ix_op_visits_day ON op_visits (business_date, doctor_id, status);
CREATE INDEX ix_op_visits_patient ON op_visits (patient_id, department_id, created_at);

-- One row per doctor per day; the update takes the row lock, so two counters never share a token.
CREATE TABLE op_token_counters (
  doctor_id      BIGINT  NOT NULL,
  business_date  DATE    NOT NULL,
  last_no        INT     NOT NULL,
  CONSTRAINT pk_op_token_counters PRIMARY KEY (doctor_id, business_date),
  CONSTRAINT fk_op_token_counters_doctor FOREIGN KEY (doctor_id) REFERENCES doctors (id)
);

CREATE TABLE op_case_sheets (
  visit_id        BIGINT         NOT NULL,
  complaints      VARCHAR(2000)  NULL,
  history         VARCHAR(2000)  NULL,
  examination     VARCHAR(2000)  NULL,
  diagnosis       VARCHAR(1000)  NULL,
  advice          VARCHAR(2000)  NULL,
  follow_up_date  DATE           NULL,
  locked          BOOLEAN        NOT NULL DEFAULT FALSE,
  drug_order_id   BIGINT         NULL,
  test_order_id   BIGINT         NULL,
  test_bill_id    BIGINT         NULL,
  updated_at      DATETIME(3)    NOT NULL,
  updated_by      BIGINT         NOT NULL,
  version         INT            NOT NULL DEFAULT 0,
  CONSTRAINT pk_op_case_sheets PRIMARY KEY (visit_id),
  CONSTRAINT fk_op_case_sheets_visit FOREIGN KEY (visit_id) REFERENCES op_visits (id),
  CONSTRAINT fk_op_case_sheets_bill FOREIGN KEY (test_bill_id) REFERENCES bills (id),
  CONSTRAINT fk_op_case_sheets_by FOREIGN KEY (updated_by) REFERENCES users (id)
);

CREATE TABLE op_prescription_lines (
  id            BIGINT         NOT NULL AUTO_INCREMENT,
  visit_id      BIGINT         NOT NULL,
  line_no       INT            NOT NULL,
  item_id       BIGINT         NOT NULL,
  item_name     VARCHAR(160)   NOT NULL,
  dose          VARCHAR(40)    NOT NULL,
  frequency     VARCHAR(20)    NOT NULL,
  days          INT            NOT NULL,
  instructions  VARCHAR(100)   NULL,
  qty           DECIMAL(10, 2) NOT NULL,
  CONSTRAINT pk_op_prescription_lines PRIMARY KEY (id),
  CONSTRAINT uk_op_prescription_lines UNIQUE (visit_id, line_no),
  CONSTRAINT fk_op_prescription_visit FOREIGN KEY (visit_id) REFERENCES op_visits (id),
  CONSTRAINT fk_op_prescription_item FOREIGN KEY (item_id) REFERENCES items (id),
  CONSTRAINT ck_op_prescription_qty CHECK (qty > 0 AND days > 0)
);

CREATE TABLE op_investigations (
  id         BIGINT        NOT NULL AUTO_INCREMENT,
  visit_id   BIGINT        NOT NULL,
  line_no    INT           NOT NULL,
  tariff_id  BIGINT        NOT NULL,
  name       VARCHAR(160)  NOT NULL,
  CONSTRAINT pk_op_investigations PRIMARY KEY (id),
  CONSTRAINT uk_op_investigations UNIQUE (visit_id, line_no),
  CONSTRAINT fk_op_investigations_visit FOREIGN KEY (visit_id) REFERENCES op_visits (id),
  CONSTRAINT fk_op_investigations_tariff FOREIGN KEY (tariff_id) REFERENCES tariff (id)
);

CREATE TABLE pharmacy_sales (
  id              BIGINT         NOT NULL AUTO_INCREMENT,
  bill_no         VARCHAR(20)    NOT NULL,
  channel         VARCHAR(12)    NOT NULL,
  patient_id      BIGINT         NULL,
  customer_name   VARCHAR(100)   NULL,
  customer_phone  VARCHAR(10)    NULL,
  doctor_id       BIGINT         NULL,
  outside_doctor  VARCHAR(100)   NULL,
  order_id        BIGINT         NULL,
  receipt_no      VARCHAR(20)    NULL,
  gross           DECIMAL(12, 2) NOT NULL,
  round_off       DECIMAL(6, 2)  NOT NULL DEFAULT 0,
  total           DECIMAL(12, 2) NOT NULL,
  paid            DECIMAL(12, 2) NOT NULL DEFAULT 0,
  refunded        DECIMAL(12, 2) NOT NULL DEFAULT 0,
  refund_due      DECIMAL(12, 2) NOT NULL DEFAULT 0,
  status          VARCHAR(16)    NOT NULL,
  cancel_reason   VARCHAR(200)   NULL,
  approval_id     BIGINT         NULL,
  created_at      DATETIME(3)    NOT NULL,
  created_by      BIGINT         NOT NULL,
  business_date   DATE           NOT NULL,
  version         INT            NOT NULL DEFAULT 0,
  CONSTRAINT pk_pharmacy_sales PRIMARY KEY (id),
  CONSTRAINT uk_pharmacy_sales_no UNIQUE (bill_no),
  CONSTRAINT fk_pharmacy_sales_patient FOREIGN KEY (patient_id) REFERENCES patients (id),
  CONSTRAINT fk_pharmacy_sales_doctor FOREIGN KEY (doctor_id) REFERENCES doctors (id),
  CONSTRAINT fk_pharmacy_sales_approval FOREIGN KEY (approval_id) REFERENCES approval_requests (id),
  CONSTRAINT fk_pharmacy_sales_created_by FOREIGN KEY (created_by) REFERENCES users (id),
  CONSTRAINT fk_pharmacy_sales_business_date FOREIGN KEY (business_date) REFERENCES business_days (business_date),
  CONSTRAINT ck_pharmacy_sales_channel CHECK (channel IN ('PRESCRIPTION', 'COUNTER')),
  CONSTRAINT ck_pharmacy_sales_status CHECK (status IN ('UNPAID', 'PARTIALLY_PAID', 'PAID',
    'CANCEL_PENDING', 'REFUND_DUE', 'CANCELLED')),
  CONSTRAINT ck_pharmacy_sales_money CHECK (gross >= 0 AND total >= 0 AND paid >= 0
    AND refunded >= 0 AND refund_due >= 0 AND refunded <= paid)
);
CREATE INDEX ix_pharmacy_sales_date ON pharmacy_sales (business_date, id);
CREATE INDEX ix_pharmacy_sales_patient ON pharmacy_sales (patient_id, id);
CREATE INDEX ix_pharmacy_sales_status ON pharmacy_sales (status, id);

CREATE TABLE pharmacy_sale_lines (
  id             BIGINT         NOT NULL AUTO_INCREMENT,
  sale_id        BIGINT         NOT NULL,
  line_no        INT            NOT NULL,
  item_id        BIGINT         NOT NULL,
  batch_id       BIGINT         NOT NULL,
  item_name      VARCHAR(160)   NOT NULL,
  batch_no       VARCHAR(40)    NOT NULL,
  expiry_date    DATE           NULL,
  qty            DECIMAL(10, 2) NOT NULL,
  mrp            DECIMAL(12, 2) NOT NULL,
  gst_pct        DECIMAL(5, 2)  NOT NULL,
  amount         DECIMAL(12, 2) NOT NULL,
  taxable        DECIMAL(12, 2) NOT NULL,
  gst            DECIMAL(12, 2) NOT NULL,
  purchase_rate  DECIMAL(12, 2) NULL,
  returned_qty   DECIMAL(10, 2) NOT NULL DEFAULT 0,
  order_item_id  BIGINT         NULL,
  CONSTRAINT pk_pharmacy_sale_lines PRIMARY KEY (id),
  CONSTRAINT uk_pharmacy_sale_lines UNIQUE (sale_id, line_no),
  CONSTRAINT fk_pharmacy_sale_lines_sale FOREIGN KEY (sale_id) REFERENCES pharmacy_sales (id),
  CONSTRAINT fk_pharmacy_sale_lines_item FOREIGN KEY (item_id) REFERENCES items (id),
  CONSTRAINT fk_pharmacy_sale_lines_batch FOREIGN KEY (batch_id) REFERENCES batches (id),
  CONSTRAINT ck_pharmacy_sale_lines_qty CHECK (qty > 0 AND returned_qty >= 0 AND returned_qty <= qty)
);
CREATE INDEX ix_pharmacy_sale_lines_item ON pharmacy_sale_lines (item_id);

CREATE TABLE pharmacy_returns (
  id             BIGINT         NOT NULL AUTO_INCREMENT,
  return_no      VARCHAR(20)    NOT NULL,
  sale_id        BIGINT         NOT NULL,
  status         VARCHAR(10)    NOT NULL,
  reason         VARCHAR(200)   NOT NULL,
  amount         DECIMAL(12, 2) NOT NULL,
  approval_id    BIGINT         NULL,
  decided_by     BIGINT         NULL,
  decided_at     DATETIME(3)    NULL,
  decision_note  VARCHAR(200)   NULL,
  created_at     DATETIME(3)    NOT NULL,
  created_by     BIGINT         NOT NULL,
  CONSTRAINT pk_pharmacy_returns PRIMARY KEY (id),
  CONSTRAINT uk_pharmacy_returns_no UNIQUE (return_no),
  CONSTRAINT fk_pharmacy_returns_sale FOREIGN KEY (sale_id) REFERENCES pharmacy_sales (id),
  CONSTRAINT fk_pharmacy_returns_approval FOREIGN KEY (approval_id) REFERENCES approval_requests (id),
  CONSTRAINT fk_pharmacy_returns_created_by FOREIGN KEY (created_by) REFERENCES users (id),
  CONSTRAINT ck_pharmacy_returns_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
  CONSTRAINT ck_pharmacy_returns_amount CHECK (amount > 0)
);
CREATE INDEX ix_pharmacy_returns_sale ON pharmacy_returns (sale_id);

CREATE TABLE pharmacy_return_lines (
  id            BIGINT         NOT NULL AUTO_INCREMENT,
  return_id     BIGINT         NOT NULL,
  sale_line_id  BIGINT         NOT NULL,
  qty           DECIMAL(10, 2) NOT NULL,
  disposition   VARCHAR(12)    NOT NULL,
  amount        DECIMAL(12, 2) NOT NULL,
  CONSTRAINT pk_pharmacy_return_lines PRIMARY KEY (id),
  CONSTRAINT fk_pharmacy_return_lines_return FOREIGN KEY (return_id) REFERENCES pharmacy_returns (id),
  CONSTRAINT fk_pharmacy_return_lines_line FOREIGN KEY (sale_line_id) REFERENCES pharmacy_sale_lines (id),
  CONSTRAINT ck_pharmacy_return_lines_disposition CHECK (disposition IN ('RESTOCK', 'QUARANTINE', 'WRITE_OFF')),
  CONSTRAINT ck_pharmacy_return_lines_qty CHECK (qty > 0)
);

CREATE TABLE pharmacy_counts (
  id              BIGINT         NOT NULL AUTO_INCREMENT,
  business_date   DATE           NOT NULL,
  status          VARCHAR(10)    NOT NULL,
  shortage_value  DECIMAL(12, 2) NOT NULL DEFAULT 0,
  created_at      DATETIME(3)    NOT NULL,
  created_by      BIGINT         NOT NULL,
  reviewed_by     BIGINT         NULL,
  reviewed_at     DATETIME(3)    NULL,
  review_note     VARCHAR(200)   NULL,
  CONSTRAINT pk_pharmacy_counts PRIMARY KEY (id),
  CONSTRAINT uk_pharmacy_counts_day UNIQUE (business_date),
  CONSTRAINT fk_pharmacy_counts_created_by FOREIGN KEY (created_by) REFERENCES users (id),
  CONSTRAINT fk_pharmacy_counts_reviewed_by FOREIGN KEY (reviewed_by) REFERENCES users (id),
  CONSTRAINT ck_pharmacy_counts_status CHECK (status IN ('CLOSED', 'SUBMITTED', 'REVIEWED'))
);

CREATE TABLE pharmacy_count_lines (
  id          BIGINT         NOT NULL AUTO_INCREMENT,
  count_id    BIGINT         NOT NULL,
  item_id     BIGINT         NOT NULL,
  item_name   VARCHAR(160)   NOT NULL,
  expected    DECIMAL(12, 2) NOT NULL,
  counted     DECIMAL(12, 2) NOT NULL,
  difference  DECIMAL(12, 2) NOT NULL,
  value       DECIMAL(12, 2) NOT NULL,
  remark      VARCHAR(200)   NULL,
  CONSTRAINT pk_pharmacy_count_lines PRIMARY KEY (id),
  CONSTRAINT fk_pharmacy_count_lines_count FOREIGN KEY (count_id) REFERENCES pharmacy_counts (id),
  CONSTRAINT fk_pharmacy_count_lines_item FOREIGN KEY (item_id) REFERENCES items (id)
);

INSERT INTO settings (setting_key, module, value) VALUES
  ('op.freeReturnHours', 'op', CAST('"48"' AS JSON)),
  ('op.skipPlaces', 'op', CAST('"3"' AS JSON)),
  ('op.maxSkips', 'op', CAST('"2"' AS JSON)),
  ('pharmacy.countItems', 'pharmacy', CAST('"15"' AS JSON)),
  ('pharmacy.receiptNote', 'pharmacy', CAST('"Medicines once sold are taken back only with the bill, unopened and within 7 days."' AS JSON)),
  ('pharmacy.drugLicence', 'pharmacy', CAST('""' AS JSON)),
  ('pharmacy.gstin', 'pharmacy', CAST('""' AS JSON));

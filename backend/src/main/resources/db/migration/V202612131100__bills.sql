-- Phase 5: the bills box (docs/modules/05-billing.md, D-044). One table for every kind of bill
-- (K20 C-2): HOSPITAL now; CONSULTATION, SERVICES, IP_INTERIM and IP_FINAL arrive with OP and IP.
-- A bill is never edited after saving: a change is a cancellation (with approval) or a new bill.

CREATE TABLE bills (
  id                  BIGINT         NOT NULL AUTO_INCREMENT,
  bill_no             VARCHAR(20)    NOT NULL,
  kind                VARCHAR(12)    NOT NULL,
  patient_id          BIGINT         NOT NULL,
  -- The patient as printed on the bill; a later change of name or mobile does not rewrite a bill.
  patient_uhid        VARCHAR(20)    NOT NULL,
  patient_name        VARCHAR(100)   NOT NULL,
  patient_gender      CHAR(1)        NOT NULL,
  patient_age         VARCHAR(12)    NOT NULL,
  patient_mobile      VARCHAR(10)    NOT NULL,
  requested_by        VARCHAR(8)     NOT NULL,
  doctor_id           BIGINT         NULL,
  outside_doctor      VARCHAR(100)   NULL,
  gross               DECIMAL(12, 2) NOT NULL,
  discount            DECIMAL(12, 2) NOT NULL DEFAULT 0,
  discount_reason     VARCHAR(200)   NULL,
  net                 DECIMAL(12, 2) NOT NULL,
  round_off           DECIMAL(6, 2)  NOT NULL DEFAULT 0,
  payable             DECIMAL(12, 2) NOT NULL,
  paid                DECIMAL(12, 2) NOT NULL DEFAULT 0,
  refunded            DECIMAL(12, 2) NOT NULL DEFAULT 0,
  status              VARCHAR(16)    NOT NULL,
  approval_id         BIGINT         NULL,
  cancel_reason       VARCHAR(200)   NULL,
  status_before       VARCHAR(16)    NULL,
  created_at          DATETIME(3)    NOT NULL,
  created_by          BIGINT         NOT NULL,
  business_date       DATE           NOT NULL,
  version             INT            NOT NULL DEFAULT 0,
  CONSTRAINT pk_bills PRIMARY KEY (id),
  CONSTRAINT uk_bills_no UNIQUE (bill_no),
  CONSTRAINT fk_bills_patient FOREIGN KEY (patient_id) REFERENCES patients (id),
  CONSTRAINT fk_bills_doctor FOREIGN KEY (doctor_id) REFERENCES doctors (id),
  CONSTRAINT fk_bills_created_by FOREIGN KEY (created_by) REFERENCES users (id),
  CONSTRAINT fk_bills_business_date FOREIGN KEY (business_date) REFERENCES business_days (business_date),
  CONSTRAINT fk_bills_approval FOREIGN KEY (approval_id) REFERENCES approval_requests (id),
  CONSTRAINT ck_bills_kind CHECK (kind IN ('HOSPITAL', 'CONSULTATION', 'SERVICES', 'IP_INTERIM', 'IP_FINAL')),
  CONSTRAINT ck_bills_requested_by CHECK (requested_by IN ('PATIENT', 'DOCTOR', 'OUTSIDE')),
  CONSTRAINT ck_bills_status CHECK (status IN ('UNPAID', 'PARTIALLY_PAID', 'PAID', 'DISCOUNT_PENDING',
    'CANCEL_PENDING', 'REFUND_DUE', 'CANCELLED')),
  CONSTRAINT ck_bills_money CHECK (gross >= 0 AND discount >= 0 AND discount <= gross AND net >= 0
    AND payable >= 0 AND paid >= 0 AND refunded >= 0 AND refunded <= paid)
);
CREATE INDEX ix_bills_patient ON bills (patient_id, created_at);
CREATE INDEX ix_bills_date ON bills (business_date, id);
CREATE INDEX ix_bills_status ON bills (status, id);

CREATE TABLE bill_lines (
  id          BIGINT         NOT NULL AUTO_INCREMENT,
  bill_id     BIGINT         NOT NULL,
  line_no     INT            NOT NULL,
  tariff_id   BIGINT         NULL,
  code        VARCHAR(24)    NOT NULL,
  name        VARCHAR(160)   NOT NULL,
  group_name  VARCHAR(40)    NOT NULL,
  qty         DECIMAL(10, 2) NOT NULL,
  rate        DECIMAL(12, 2) NOT NULL,
  amount      DECIMAL(12, 2) NOT NULL,
  CONSTRAINT pk_bill_lines PRIMARY KEY (id),
  CONSTRAINT uk_bill_lines_no UNIQUE (bill_id, line_no),
  CONSTRAINT fk_bill_lines_bill FOREIGN KEY (bill_id) REFERENCES bills (id),
  CONSTRAINT fk_bill_lines_tariff FOREIGN KEY (tariff_id) REFERENCES tariff (id),
  CONSTRAINT ck_bill_lines_money CHECK (qty > 0 AND rate >= 0 AND amount >= 0)
);

-- The register and the printout read every payment of a bill.
CREATE INDEX ix_payments_bill ON payments (bill_id, id);

-- Print wording the owner can change in Settings without a release (D-044).
INSERT INTO settings (setting_key, module, value) VALUES
  ('billing.discountLimitPct', 'billing', CAST('"10"' AS JSON)),
  ('print.email', 'print', CAST('""' AS JSON)),
  ('print.gstNote', 'print', CAST('"Healthcare services are exempt from GST; no GST is collected on this bill."' AS JSON)),
  ('print.receiptNote', 'print', CAST('"UPI and card payments are subject to realisation."' AS JSON)),
  ('print.footerNote', 'print', CAST('""' AS JSON)),
  ('print.paper', 'print', CAST('"A4"' AS JSON));

-- Phase 7 Lab Part 2, slice L2c (docs/modules/07-lab-part2.md §7): critical calls, verification.
-- The signer's details are kept as they were at signing, so an old report never changes.
ALTER TABLE lab_result_sets
  ADD COLUMN verified_by          BIGINT       NULL,
  ADD COLUMN verified_at          DATETIME(3)  NULL,
  ADD COLUMN report_no            VARCHAR(16)  NULL,
  ADD COLUMN signer_name          VARCHAR(120) NULL,
  ADD COLUMN signer_qualification VARCHAR(100) NULL,
  ADD COLUMN signer_reg_no        VARCHAR(40)  NULL,
  ADD COLUMN signature_file_id    BIGINT       NULL,
  ADD COLUMN escalated_at         DATETIME(3)  NULL,
  ADD CONSTRAINT uk_lab_result_sets_report_no UNIQUE (report_no),
  ADD CONSTRAINT ck_lab_result_sets_verified
    CHECK ((verified_at IS NULL) = (report_no IS NULL) AND (verified_at IS NULL) = (verified_by IS NULL));
CREATE INDEX ix_lab_result_sets_critical ON lab_result_sets (critical_since);

-- Append-only (LR-28): every try to reach the doctor, also the failed ones.
CREATE TABLE lab_critical_calls (
  id              BIGINT       NOT NULL AUTO_INCREMENT,
  order_item_id   BIGINT       NOT NULL,
  to_name         VARCHAR(120) NOT NULL,
  to_role         VARCHAR(12)  NOT NULL,
  phone           VARCHAR(20)  NULL,
  outcome         VARCHAR(16)  NOT NULL,
  read_back       BOOLEAN      NOT NULL,
  note            VARCHAR(200) NULL,
  critical_values VARCHAR(300) NOT NULL,
  called_by       BIGINT       NOT NULL,
  called_at       DATETIME(3)  NOT NULL,
  CONSTRAINT pk_lab_critical_calls PRIMARY KEY (id),
  CONSTRAINT fk_lab_critical_calls_item FOREIGN KEY (order_item_id) REFERENCES order_items (id),
  CONSTRAINT ck_lab_critical_calls_role CHECK (to_role IN ('DOCTOR', 'WARD_NURSE', 'DUTY_DOCTOR')),
  CONSTRAINT ck_lab_critical_calls_outcome
    CHECK (outcome IN ('INFORMED', 'NOT_REACHABLE', 'LEFT_MESSAGE')),
  CONSTRAINT ck_lab_critical_calls_read_back CHECK (outcome <> 'INFORMED' OR read_back)
);
CREATE INDEX ix_lab_critical_calls_item ON lab_critical_calls (order_item_id, called_at);

INSERT INTO settings (setting_key, module, value) VALUES
  ('lab.secondPersonVerification', 'lab', CAST('true' AS JSON)),
  ('lab.signatoryOnly', 'lab', CAST('true' AS JSON)),
  ('lab.criticalCallRequired', 'lab', CAST('true' AS JSON)),
  ('lab.criticalEscalateMins', 'lab', CAST('15' AS JSON));

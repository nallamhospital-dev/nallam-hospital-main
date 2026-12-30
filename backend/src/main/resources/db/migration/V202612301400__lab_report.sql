-- Phase 7 Lab Part 2, slice L2d (docs/modules/07-lab-part2.md §7): report, amendments, hand-over,
-- notifiable register. Additive only.
ALTER TABLE lab_result_sets
  ADD COLUMN report_head  JSON        NULL,
  ADD COLUMN print_count  INT         NOT NULL DEFAULT 0,
  ADD COLUMN amendment_no INT         NOT NULL DEFAULT 0,
  ADD COLUMN amended_at   DATETIME(3) NULL;

-- Append-only (LR-25): the released version each amendment replaced, with its signer.
CREATE TABLE lab_report_amendments (
  id                 BIGINT       NOT NULL AUTO_INCREMENT,
  order_item_id      BIGINT       NOT NULL,
  amendment_no       INT          NOT NULL,
  reason             VARCHAR(300) NOT NULL,
  changes            JSON         NOT NULL,
  prev_values        JSON         NOT NULL,
  prev_signer        VARCHAR(280) NULL,
  prev_signed_at     DATETIME(3)  NOT NULL,
  amended_by         BIGINT       NOT NULL,
  amended_at         DATETIME(3)  NOT NULL,
  CONSTRAINT pk_lab_report_amendments PRIMARY KEY (id),
  CONSTRAINT uk_lab_report_amendments UNIQUE (order_item_id, amendment_no),
  CONSTRAINT fk_lab_report_amendments_item FOREIGN KEY (order_item_id) REFERENCES order_items (id)
);

ALTER TABLE lab_visits
  ADD COLUMN handed_over_at        DATETIME(3)  NULL,
  ADD COLUMN handed_over_by        BIGINT       NULL,
  ADD COLUMN handed_to             VARCHAR(12)  NULL,
  ADD COLUMN handed_to_name        VARCHAR(120) NULL,
  ADD COLUMN post_test_counselled  BOOLEAN      NULL,
  ADD COLUMN authorisation_seen    BOOLEAN      NULL,
  ADD CONSTRAINT ck_lab_visits_handed_to
    CHECK (handed_to IS NULL OR handed_to IN ('SELF', 'ATTENDER', 'DOCTOR_STAFF'));

-- LR-27: every positive result of a notifiable test, until its portal ID is recorded.
CREATE TABLE lab_notifiables (
  order_item_id   BIGINT       NOT NULL,
  program         VARCHAR(8)   NOT NULL,
  status          VARCHAR(10)  NOT NULL,
  positive_at     DATETIME(3)  NOT NULL,
  due_at          DATETIME(3)  NOT NULL,
  portal_ref      VARCHAR(60)  NULL,
  note            VARCHAR(200) NULL,
  reported_by     BIGINT       NULL,
  reported_at     DATETIME(3)  NULL,
  overdue_told_at DATETIME(3)  NULL,
  CONSTRAINT pk_lab_notifiables PRIMARY KEY (order_item_id),
  CONSTRAINT fk_lab_notifiables_item FOREIGN KEY (order_item_id) REFERENCES order_items (id),
  CONSTRAINT ck_lab_notifiables_status CHECK (status IN ('PENDING', 'REPORTED', 'WITHDRAWN')),
  CONSTRAINT ck_lab_notifiables_ref CHECK (status <> 'REPORTED' OR portal_ref IS NOT NULL)
);
CREATE INDEX ix_lab_notifiables_status ON lab_notifiables (status, due_at);

INSERT INTO settings (setting_key, module, value) VALUES
  ('lab.payBeforeHandover', 'lab', CAST('true' AS JSON)),
  ('lab.notifyWithinHours', 'lab', CAST('24' AS JSON));

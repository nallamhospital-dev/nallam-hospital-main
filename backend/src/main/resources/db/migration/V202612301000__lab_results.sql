-- Phase 7 Lab Part 2, slice L2b (docs/modules/07-lab-part2.md §7): receive, reject, results.
-- The lab keeps its own state per LAB order item, so the order box's statuses stay as they are.

ALTER TABLE lab_samples
  ADD COLUMN rejected_count     INT          NOT NULL DEFAULT 0,
  ADD COLUMN last_reject_reason VARCHAR(120) NULL,
  ADD COLUMN last_rejected_at   DATETIME(3)  NULL,
  ADD COLUMN last_rejected_by   BIGINT       NULL;

-- One row per test with results: the format frozen at entry (range used per row, LR-29).
CREATE TABLE lab_result_sets (
  order_item_id  BIGINT      NOT NULL,
  lab_visit_id   BIGINT      NOT NULL,
  sample_id      BIGINT      NOT NULL,
  format         JSON        NOT NULL,
  entered_by     BIGINT      NOT NULL,
  entered_at     DATETIME(3) NOT NULL,
  critical       BOOLEAN     NOT NULL DEFAULT FALSE,
  critical_since DATETIME(3) NULL,
  version        INT         NOT NULL DEFAULT 0,
  CONSTRAINT pk_lab_result_sets PRIMARY KEY (order_item_id),
  CONSTRAINT fk_lab_result_sets_item FOREIGN KEY (order_item_id) REFERENCES order_items (id),
  CONSTRAINT fk_lab_result_sets_visit FOREIGN KEY (lab_visit_id) REFERENCES lab_visits (id),
  CONSTRAINT fk_lab_result_sets_sample FOREIGN KEY (sample_id) REFERENCES lab_samples (id)
);
CREATE INDEX ix_lab_result_sets_visit ON lab_result_sets (lab_visit_id);

CREATE TABLE lab_results (
  order_item_id BIGINT         NOT NULL,
  sort_order    INT            NOT NULL,
  name          VARCHAR(80)    NOT NULL,
  value_text    VARCHAR(60)    NOT NULL,
  value_num     DECIMAL(14, 4) NULL,
  flag          VARCHAR(2)     NOT NULL DEFAULT '',
  CONSTRAINT pk_lab_results PRIMARY KEY (order_item_id, sort_order),
  CONSTRAINT fk_lab_results_set FOREIGN KEY (order_item_id) REFERENCES lab_result_sets (order_item_id)
    ON DELETE CASCADE,
  CONSTRAINT ck_lab_results_flag CHECK (flag IN ('', 'L', 'H', 'LL', 'HH', 'A'))
);

-- Append-only (LR-24): every changed value before release, with the reason.
CREATE TABLE lab_result_history (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  order_item_id BIGINT       NOT NULL,
  name          VARCHAR(80)  NOT NULL,
  old_value     VARCHAR(60)  NOT NULL,
  new_value     VARCHAR(60)  NOT NULL,
  reason        VARCHAR(200) NOT NULL,
  changed_by    BIGINT       NOT NULL,
  changed_at    DATETIME(3)  NOT NULL,
  CONSTRAINT pk_lab_result_history PRIMARY KEY (id),
  CONSTRAINT fk_lab_result_history_item FOREIGN KEY (order_item_id) REFERENCES order_items (id)
);
CREATE INDEX ix_lab_result_history_item ON lab_result_history (order_item_id, changed_at);

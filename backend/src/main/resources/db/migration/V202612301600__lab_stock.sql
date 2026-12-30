-- Phase 7 Lab Part 3, slice L3a (docs/modules/07-lab-part2.md §7): lab items, kits per test, use,
-- open packs and counts. Quantities stay in the shared stock ledger at place LAB; these tables
-- hold what the ledger does not know: what a unit was used for, and use beyond the record.

CREATE TABLE lab_items (
  item_id    BIGINT      NOT NULL,
  kind       VARCHAR(10) NOT NULL,
  pack_label VARCHAR(12) NOT NULL,
  pack_size  INT         NOT NULL,
  storage    VARCHAR(8)  NOT NULL,
  open_days  INT         NULL,
  ask_level  INT         NOT NULL,
  keep_level INT         NOT NULL,
  container  VARCHAR(12) NULL,
  CONSTRAINT pk_lab_items PRIMARY KEY (item_id),
  CONSTRAINT fk_lab_items_item FOREIGN KEY (item_id) REFERENCES items (id),
  CONSTRAINT ck_lab_items_kind CHECK (kind IN ('REAGENT', 'CARTRIDGE', 'CARD', 'STRIP', 'QC', 'TUBE')),
  CONSTRAINT ck_lab_items_storage CHECK (storage IN ('ROOM', 'COLD', 'FROZEN')),
  CONSTRAINT ck_lab_items_pack CHECK (pack_size >= 1),
  CONSTRAINT ck_lab_items_open CHECK (open_days IS NULL OR open_days >= 1),
  CONSTRAINT ck_lab_items_levels CHECK (ask_level >= 0 AND keep_level > ask_level),
  CONSTRAINT ck_lab_items_container CHECK ((kind = 'TUBE') = (container IS NOT NULL))
);

CREATE TABLE lab_test_kits (
  tariff_id BIGINT        NOT NULL,
  item_id   BIGINT        NOT NULL,
  qty       DECIMAL(8, 2) NOT NULL,
  CONSTRAINT pk_lab_test_kits PRIMARY KEY (tariff_id, item_id),
  CONSTRAINT fk_lab_test_kits_test FOREIGN KEY (tariff_id) REFERENCES lab_tests (tariff_id),
  CONSTRAINT fk_lab_test_kits_item FOREIGN KEY (item_id) REFERENCES lab_items (item_id),
  CONSTRAINT ck_lab_test_kits_qty CHECK (qty > 0)
);

-- What each unit was used for. short_qty: used without stock on record; a delivery that is
-- confirmed later, or a count, settles it (the ledger itself never goes below zero).
CREATE TABLE lab_kit_uses (
  id            BIGINT         NOT NULL AUTO_INCREMENT,
  item_id       BIGINT         NOT NULL,
  kind          VARCHAR(8)     NOT NULL,
  qty           DECIMAL(12, 2) NOT NULL,
  short_qty     DECIMAL(12, 2) NOT NULL DEFAULT 0,
  order_item_id BIGINT         NULL,
  sample_id     BIGINT         NULL,
  count_id      BIGINT         NULL,
  note          VARCHAR(200)   NULL,
  business_date DATE           NOT NULL,
  used_at       DATETIME(3)    NOT NULL,
  used_by       BIGINT         NOT NULL,
  CONSTRAINT pk_lab_kit_uses PRIMARY KEY (id),
  CONSTRAINT fk_lab_kit_uses_item FOREIGN KEY (item_id) REFERENCES lab_items (item_id),
  CONSTRAINT fk_lab_kit_uses_order FOREIGN KEY (order_item_id) REFERENCES order_items (id),
  CONSTRAINT fk_lab_kit_uses_sample FOREIGN KEY (sample_id) REFERENCES lab_samples (id),
  CONSTRAINT ck_lab_kit_uses_kind
    CHECK (kind IN ('TEST', 'REPEAT', 'QC', 'WASTAGE', 'EXPIRED', 'COUNT')),
  CONSTRAINT ck_lab_kit_uses_qty CHECK (qty > 0 OR kind = 'COUNT'),
  CONSTRAINT ck_lab_kit_uses_short CHECK (short_qty >= 0)
);
CREATE INDEX ix_lab_kit_uses_item_date ON lab_kit_uses (item_id, business_date);
CREATE INDEX ix_lab_kit_uses_sample ON lab_kit_uses (sample_id);

CREATE TABLE lab_open_packs (
  id        BIGINT      NOT NULL AUTO_INCREMENT,
  item_id   BIGINT      NOT NULL,
  batch_id  BIGINT      NOT NULL,
  opened_at DATETIME(3) NOT NULL,
  opened_by BIGINT      NOT NULL,
  use_by    DATE        NULL,
  closed_at DATETIME(3) NULL,
  closed_by BIGINT      NULL,
  CONSTRAINT pk_lab_open_packs PRIMARY KEY (id),
  CONSTRAINT fk_lab_open_packs_item FOREIGN KEY (item_id) REFERENCES lab_items (item_id),
  CONSTRAINT fk_lab_open_packs_batch FOREIGN KEY (batch_id) REFERENCES batches (id)
);
CREATE INDEX ix_lab_open_packs_open ON lab_open_packs (item_id, closed_at);

CREATE TABLE lab_counts (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  business_date DATE         NOT NULL,
  status        VARCHAR(10)  NOT NULL,
  counted_at    DATETIME(3)  NOT NULL,
  counted_by    BIGINT       NOT NULL,
  reviewed_at   DATETIME(3)  NULL,
  reviewed_by   BIGINT       NULL,
  review_note   VARCHAR(300) NULL,
  CONSTRAINT pk_lab_counts PRIMARY KEY (id),
  CONSTRAINT ck_lab_counts_status CHECK (status IN ('MATCHED', 'SUBMITTED', 'REVIEWED'))
);

CREATE TABLE lab_count_lines (
  count_id    BIGINT         NOT NULL,
  item_id     BIGINT         NOT NULL,
  system_qty  DECIMAL(12, 2) NOT NULL,
  counted_qty DECIMAL(12, 2) NOT NULL,
  CONSTRAINT pk_lab_count_lines PRIMARY KEY (count_id, item_id),
  CONSTRAINT fk_lab_count_lines_count FOREIGN KEY (count_id) REFERENCES lab_counts (id),
  CONSTRAINT fk_lab_count_lines_item FOREIGN KEY (item_id) REFERENCES lab_items (item_id),
  CONSTRAINT ck_lab_count_lines_counted CHECK (counted_qty >= 0)
);

INSERT INTO settings (setting_key, module, value) VALUES
  ('lab.kitVarianceTolerance', 'lab', CAST('2' AS JSON));

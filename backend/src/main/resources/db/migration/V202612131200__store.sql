-- Phase 5 Store, slice 1 (docs/modules/05-store.md, D-045): receive stock (GRN), Store → Pharmacy
-- transfers and stock corrections. Stock itself moves only through stock_movements (common box).

CREATE TABLE grns (
  id               BIGINT         NOT NULL AUTO_INCREMENT,
  grn_no           VARCHAR(16)    NOT NULL,
  supplier_id      BIGINT         NOT NULL,
  invoice_no       VARCHAR(40)    NOT NULL,
  -- invoice_no while the bill counts; NULL once rejected, so the same bill can be entered again.
  invoice_key      VARCHAR(40)    NULL,
  invoice_date     DATE           NOT NULL,
  location_id      BIGINT         NOT NULL,
  docs_note        VARCHAR(200)   NULL,
  subtotal         DECIMAL(14, 2) NOT NULL,
  tax              DECIMAL(14, 2) NOT NULL,
  total            DECIMAL(14, 2) NOT NULL,
  exceptions       VARCHAR(500)   NULL,
  status           VARCHAR(16)    NOT NULL,
  approval_id      BIGINT         NULL,
  created_at       DATETIME(3)    NOT NULL,
  created_by       BIGINT         NOT NULL,
  posted_at        DATETIME(3)    NULL,
  business_date    DATE           NOT NULL,
  version          INT            NOT NULL DEFAULT 0,
  CONSTRAINT pk_grns PRIMARY KEY (id),
  CONSTRAINT uk_grns_no UNIQUE (grn_no),
  CONSTRAINT uk_grns_invoice UNIQUE (supplier_id, invoice_key),
  CONSTRAINT fk_grns_supplier FOREIGN KEY (supplier_id) REFERENCES suppliers (id),
  CONSTRAINT fk_grns_location FOREIGN KEY (location_id) REFERENCES stock_locations (id),
  CONSTRAINT fk_grns_created_by FOREIGN KEY (created_by) REFERENCES users (id),
  CONSTRAINT fk_grns_approval FOREIGN KEY (approval_id) REFERENCES approval_requests (id),
  CONSTRAINT fk_grns_business_date FOREIGN KEY (business_date) REFERENCES business_days (business_date),
  CONSTRAINT ck_grns_status CHECK (status IN ('PENDING_APPROVAL', 'POSTED', 'REJECTED'))
);
CREATE INDEX ix_grns_date ON grns (business_date, id);

CREATE TABLE grn_lines (
  id             BIGINT         NOT NULL AUTO_INCREMENT,
  grn_id         BIGINT         NOT NULL,
  line_no        INT            NOT NULL,
  item_id        BIGINT         NOT NULL,
  batch_no       VARCHAR(40)    NOT NULL,
  mfg_date       DATE           NULL,
  expiry_date    DATE           NULL,
  invoice_qty    DECIMAL(12, 2) NOT NULL,
  received_qty   DECIMAL(12, 2) NOT NULL,
  rate           DECIMAL(12, 2) NOT NULL,
  mrp            DECIMAL(12, 2) NULL,
  gst_pct        DECIMAL(5, 2)  NOT NULL,
  amount         DECIMAL(14, 2) NOT NULL,
  batch_id       BIGINT         NULL,
  CONSTRAINT pk_grn_lines PRIMARY KEY (id),
  CONSTRAINT uk_grn_lines_no UNIQUE (grn_id, line_no),
  CONSTRAINT fk_grn_lines_grn FOREIGN KEY (grn_id) REFERENCES grns (id),
  CONSTRAINT fk_grn_lines_item FOREIGN KEY (item_id) REFERENCES items (id),
  CONSTRAINT fk_grn_lines_batch FOREIGN KEY (batch_id) REFERENCES batches (id),
  CONSTRAINT ck_grn_lines_qty CHECK (invoice_qty > 0 AND received_qty > 0 AND rate >= 0)
);

CREATE TABLE stock_transfers (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  transfer_no   VARCHAR(16)  NOT NULL,
  from_location BIGINT       NOT NULL,
  to_location   BIGINT       NOT NULL,
  note          VARCHAR(200) NULL,
  created_at    DATETIME(3)  NOT NULL,
  created_by    BIGINT       NOT NULL,
  business_date DATE         NOT NULL,
  CONSTRAINT pk_stock_transfers PRIMARY KEY (id),
  CONSTRAINT uk_stock_transfers_no UNIQUE (transfer_no),
  CONSTRAINT fk_stock_transfers_from FOREIGN KEY (from_location) REFERENCES stock_locations (id),
  CONSTRAINT fk_stock_transfers_to FOREIGN KEY (to_location) REFERENCES stock_locations (id),
  CONSTRAINT fk_stock_transfers_by FOREIGN KEY (created_by) REFERENCES users (id),
  CONSTRAINT fk_stock_transfers_date FOREIGN KEY (business_date) REFERENCES business_days (business_date)
);
CREATE INDEX ix_stock_transfers_date ON stock_transfers (business_date, id);

CREATE TABLE stock_transfer_lines (
  id          BIGINT         NOT NULL AUTO_INCREMENT,
  transfer_id BIGINT         NOT NULL,
  line_no     INT            NOT NULL,
  item_id     BIGINT         NOT NULL,
  batch_id    BIGINT         NOT NULL,
  qty         DECIMAL(12, 2) NOT NULL,
  CONSTRAINT pk_stock_transfer_lines PRIMARY KEY (id),
  CONSTRAINT uk_stock_transfer_lines_no UNIQUE (transfer_id, line_no),
  CONSTRAINT fk_stock_transfer_lines_transfer FOREIGN KEY (transfer_id) REFERENCES stock_transfers (id),
  CONSTRAINT fk_stock_transfer_lines_item FOREIGN KEY (item_id) REFERENCES items (id),
  CONSTRAINT fk_stock_transfer_lines_batch FOREIGN KEY (batch_id) REFERENCES batches (id),
  CONSTRAINT ck_stock_transfer_lines_qty CHECK (qty > 0)
);

CREATE TABLE stock_adjustments (
  id            BIGINT         NOT NULL AUTO_INCREMENT,
  adj_no        VARCHAR(16)    NOT NULL,
  location_id   BIGINT         NOT NULL,
  item_id       BIGINT         NOT NULL,
  batch_id      BIGINT         NOT NULL,
  system_qty    DECIMAL(12, 2) NOT NULL,
  physical_qty  DECIMAL(12, 2) NOT NULL,
  reason        VARCHAR(30)    NOT NULL,
  description   VARCHAR(300)   NOT NULL,
  high_value    BOOLEAN        NOT NULL,
  status        VARCHAR(10)    NOT NULL,
  approval_id   BIGINT         NULL,
  requested_at  DATETIME(3)    NOT NULL,
  requested_by  BIGINT         NOT NULL,
  version       INT            NOT NULL DEFAULT 0,
  CONSTRAINT pk_stock_adjustments PRIMARY KEY (id),
  CONSTRAINT uk_stock_adjustments_no UNIQUE (adj_no),
  CONSTRAINT fk_stock_adjustments_location FOREIGN KEY (location_id) REFERENCES stock_locations (id),
  CONSTRAINT fk_stock_adjustments_item FOREIGN KEY (item_id) REFERENCES items (id),
  CONSTRAINT fk_stock_adjustments_batch FOREIGN KEY (batch_id) REFERENCES batches (id),
  CONSTRAINT fk_stock_adjustments_by FOREIGN KEY (requested_by) REFERENCES users (id),
  CONSTRAINT fk_stock_adjustments_approval FOREIGN KEY (approval_id) REFERENCES approval_requests (id),
  CONSTRAINT ck_stock_adjustments_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
  CONSTRAINT ck_stock_adjustments_qty CHECK (physical_qty >= 0 AND system_qty >= 0)
);
CREATE INDEX ix_stock_adjustments_status ON stock_adjustments (status, id);

-- Stock History filters by place and time.
CREATE INDEX ix_stock_movements_place_at ON stock_movements (location_id, at);

-- K09 §12 defaults, changeable in Settings without a release.
INSERT INTO settings (setting_key, module, value) VALUES
  ('store.shortDatedDays', 'store', CAST('"30"' AS JSON)),
  ('store.discrepancyPct', 'store', CAST('"10"' AS JSON)),
  ('store.highValueBill', 'store', CAST('"250000"' AS JSON)),
  ('store.adjustmentQtyThreshold', 'store', CAST('"50"' AS JSON)),
  ('store.adjustmentValueThreshold', 'store', CAST('"5000"' AS JSON)),
  ('store.expiryWarningDays', 'store', CAST('"90"' AS JSON));

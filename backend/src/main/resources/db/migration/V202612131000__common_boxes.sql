-- The common boxes (Phase 4, docs/modules/04-common.md, ER diagram §3): payments, shifts,
-- approvals, orders and the stock ledger. After this phase these tables only grow (new columns),
-- nothing is renamed or removed. TiDB does not enforce CHECK constraints, so every rule here is
-- checked again in Java.

-- The cash drawer of one person at one counter (K13).
CREATE TABLE shifts (
  id                   BIGINT         NOT NULL AUTO_INCREMENT,
  shift_no             VARCHAR(16)    NOT NULL,
  user_id              BIGINT         NOT NULL,
  counter              VARCHAR(10)    NOT NULL,
  slot_name            VARCHAR(30)    NOT NULL,
  business_date        DATE           NOT NULL,
  started_at           DATETIME(3)    NOT NULL,
  opening_float        DECIMAL(12, 2) NOT NULL,
  closed_at            DATETIME(3)    NULL,
  expected_cash        DECIMAL(12, 2) NULL,
  counted_cash         DECIMAL(12, 2) NULL,
  difference           DECIMAL(12, 2) NULL,
  close_note           VARCHAR(200)   NULL,
  handover_to          BIGINT         NULL,
  handover_amount      DECIMAL(12, 2) NULL,
  handover_accepted_at DATETIME(3)    NULL,
  handover_note        VARCHAR(200)   NULL,
  status               VARCHAR(20)    NOT NULL,
  -- The user while the shift is OPEN or HANDOVER_PENDING, else NULL: the unique key makes "one
  -- running shift per person" hold even when two starts arrive at the same moment.
  active_user_id       BIGINT         NULL,
  verified_by          BIGINT         NULL,
  verified_at          DATETIME(3)    NULL,
  version              INT            NOT NULL DEFAULT 0,
  CONSTRAINT pk_shifts PRIMARY KEY (id),
  CONSTRAINT uk_shifts_no UNIQUE (shift_no),
  CONSTRAINT uk_shifts_active_user UNIQUE (active_user_id),
  CONSTRAINT fk_shifts_user FOREIGN KEY (user_id) REFERENCES users (id),
  CONSTRAINT fk_shifts_handover_to FOREIGN KEY (handover_to) REFERENCES users (id),
  CONSTRAINT fk_shifts_verified_by FOREIGN KEY (verified_by) REFERENCES users (id),
  CONSTRAINT fk_shifts_business_date FOREIGN KEY (business_date) REFERENCES business_days (business_date),
  CONSTRAINT ck_shifts_counter CHECK (counter IN ('MAIN', 'PHARMACY')),
  CONSTRAINT ck_shifts_status CHECK (status IN ('OPEN', 'HANDOVER_PENDING', 'HANDED_OVER', 'CLOSED', 'VERIFIED')),
  CONSTRAINT ck_shifts_float CHECK (opening_float >= 0)
);
CREATE INDEX ix_shifts_user_status ON shifts (user_id, status);
CREATE INDEX ix_shifts_handover ON shifts (handover_to, status);
CREATE INDEX ix_shifts_started ON shifts (started_at);

-- Note-by-note count at the start and the end of a shift.
CREATE TABLE shift_denominations (
  shift_id   BIGINT      NOT NULL,
  stage      VARCHAR(8)  NOT NULL,
  note_value INT         NOT NULL,
  count      INT         NOT NULL,
  CONSTRAINT pk_shift_denominations PRIMARY KEY (shift_id, stage, note_value),
  CONSTRAINT fk_shift_denominations_shift FOREIGN KEY (shift_id) REFERENCES shifts (id),
  CONSTRAINT ck_shift_denominations_stage CHECK (stage IN ('OPENING', 'CLOSING')),
  CONSTRAINT ck_shift_denominations_count CHECK (count > 0 AND note_value > 0)
);

-- Every rupee in or out, hospital and pharmacy alike (one cash process, D-043). One row per part
-- of a receipt: a split payment is one receipt number with several parts.
CREATE TABLE payments (
  id            BIGINT         NOT NULL AUTO_INCREMENT,
  receipt_no    VARCHAR(20)    NOT NULL,
  part_no       INT            NOT NULL,
  kind          VARCHAR(12)    NOT NULL,
  source        VARCHAR(10)    NOT NULL,
  counter       VARCHAR(10)    NOT NULL,
  patient_id    BIGINT         NULL,
  bill_id       BIGINT         NULL,
  admission_id  BIGINT         NULL,
  ref_type      VARCHAR(30)    NULL,
  ref_id        BIGINT         NULL,
  mode          VARCHAR(8)     NOT NULL,
  amount        DECIMAL(12, 2) NOT NULL,
  tendered      DECIMAL(12, 2) NULL,
  change_given  DECIMAL(12, 2) NULL,
  reference     VARCHAR(60)    NULL,
  paid_at       DATETIME(3)    NOT NULL,
  business_date DATE           NOT NULL,
  user_id       BIGINT         NOT NULL,
  shift_id      BIGINT         NULL,
  CONSTRAINT pk_payments PRIMARY KEY (id),
  CONSTRAINT uk_payments_receipt_part UNIQUE (receipt_no, part_no),
  CONSTRAINT fk_payments_patient FOREIGN KEY (patient_id) REFERENCES patients (id),
  CONSTRAINT fk_payments_user FOREIGN KEY (user_id) REFERENCES users (id),
  CONSTRAINT fk_payments_shift FOREIGN KEY (shift_id) REFERENCES shifts (id),
  CONSTRAINT fk_payments_business_date FOREIGN KEY (business_date) REFERENCES business_days (business_date),
  CONSTRAINT ck_payments_kind CHECK (kind IN ('PAYMENT', 'DEPOSIT', 'REFUND', 'BALANCE', 'SETTLEMENT')),
  CONSTRAINT ck_payments_source CHECK (source IN ('REG', 'OP', 'IP', 'HB', 'PHARMACY')),
  CONSTRAINT ck_payments_counter CHECK (counter IN ('MAIN', 'PHARMACY')),
  CONSTRAINT ck_payments_mode CHECK (mode IN ('CASH', 'UPI', 'CARD', 'OTHER')),
  CONSTRAINT ck_payments_amount CHECK (amount > 0)
);
CREATE INDEX ix_payments_shift ON payments (shift_id);
CREATE INDEX ix_payments_patient ON payments (patient_id, source);
CREATE INDEX ix_payments_paid_at ON payments (paid_at);

-- One inbox for everything that needs a second person (K14 §1).
CREATE TABLE approval_requests (
  id            BIGINT         NOT NULL AUTO_INCREMENT,
  type          VARCHAR(30)    NOT NULL,
  ref_type      VARCHAR(30)    NOT NULL,
  ref_id        BIGINT         NOT NULL,
  ref_label     VARCHAR(40)    NULL,
  patient_id    BIGINT         NULL,
  amount        DECIMAL(12, 2) NULL,
  pct           DECIMAL(5, 2)  NULL,
  reason        VARCHAR(300)   NOT NULL,
  snapshot      JSON           NULL,
  status        VARCHAR(12)    NOT NULL,
  requested_by  BIGINT         NOT NULL,
  requested_at  DATETIME(3)    NOT NULL,
  decided_by    BIGINT         NULL,
  decided_at    DATETIME(3)    NULL,
  decision_note VARCHAR(300)   NULL,
  version       INT            NOT NULL DEFAULT 0,
  CONSTRAINT pk_approval_requests PRIMARY KEY (id),
  CONSTRAINT fk_approval_requests_patient FOREIGN KEY (patient_id) REFERENCES patients (id),
  CONSTRAINT fk_approval_requests_requested_by FOREIGN KEY (requested_by) REFERENCES users (id),
  CONSTRAINT fk_approval_requests_decided_by FOREIGN KEY (decided_by) REFERENCES users (id),
  CONSTRAINT ck_approval_requests_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'WITHDRAWN'))
);
CREATE INDEX ix_approval_requests_status ON approval_requests (status, type, requested_at);
CREATE INDEX ix_approval_requests_ref ON approval_requests (ref_type, ref_id);

-- What a doctor or desk asked for: medicines, tests and services (ER §3).
CREATE TABLE orders (
  id                 BIGINT       NOT NULL AUTO_INCREMENT,
  order_no           VARCHAR(16)  NOT NULL,
  patient_id         BIGINT       NOT NULL,
  source             VARCHAR(12)  NOT NULL,
  op_visit_id        BIGINT       NULL,
  admission_id       BIGINT       NULL,
  doctor_id          BIGINT       NULL,
  referral_doctor_id BIGINT       NULL,
  priority           VARCHAR(8)   NOT NULL,
  rx_file_id         BIGINT       NULL,
  ordered_at         DATETIME(3)  NOT NULL,
  ordered_by         BIGINT       NOT NULL,
  business_date      DATE         NOT NULL,
  status             VARCHAR(10)  NOT NULL,
  CONSTRAINT pk_orders PRIMARY KEY (id),
  CONSTRAINT uk_orders_no UNIQUE (order_no),
  CONSTRAINT fk_orders_patient FOREIGN KEY (patient_id) REFERENCES patients (id),
  CONSTRAINT fk_orders_doctor FOREIGN KEY (doctor_id) REFERENCES doctors (id),
  CONSTRAINT fk_orders_rx_file FOREIGN KEY (rx_file_id) REFERENCES files (id),
  CONSTRAINT fk_orders_ordered_by FOREIGN KEY (ordered_by) REFERENCES users (id),
  CONSTRAINT fk_orders_business_date FOREIGN KEY (business_date) REFERENCES business_days (business_date),
  CONSTRAINT ck_orders_source CHECK (source IN ('OP', 'IP', 'EMERGENCY', 'WALK_IN', 'OUTSIDE_RX')),
  CONSTRAINT ck_orders_priority CHECK (priority IN ('ROUTINE', 'STAT')),
  CONSTRAINT ck_orders_status CHECK (status IN ('OPEN', 'COMPLETED', 'CANCELLED'))
);
CREATE INDEX ix_orders_patient ON orders (patient_id, status);

CREATE TABLE order_items (
  id           BIGINT         NOT NULL AUTO_INCREMENT,
  order_id     BIGINT         NOT NULL,
  line_no      INT            NOT NULL,
  item_kind    VARCHAR(8)     NOT NULL,
  tariff_id    BIGINT         NULL,
  item_id      BIGINT         NULL,
  qty          DECIMAL(10, 2) NOT NULL,
  dosage       VARCHAR(60)    NULL,
  status       VARCHAR(12)    NOT NULL,
  completed_at DATETIME(3)    NULL,
  completed_by BIGINT         NULL,
  version      INT            NOT NULL DEFAULT 0,
  CONSTRAINT pk_order_items PRIMARY KEY (id),
  CONSTRAINT uk_order_items_line UNIQUE (order_id, line_no),
  CONSTRAINT fk_order_items_order FOREIGN KEY (order_id) REFERENCES orders (id),
  CONSTRAINT fk_order_items_tariff FOREIGN KEY (tariff_id) REFERENCES tariff (id),
  CONSTRAINT fk_order_items_item FOREIGN KEY (item_id) REFERENCES items (id),
  CONSTRAINT fk_order_items_completed_by FOREIGN KEY (completed_by) REFERENCES users (id),
  CONSTRAINT ck_order_items_kind CHECK (item_kind IN ('DRUG', 'LAB', 'SERVICE')),
  CONSTRAINT ck_order_items_status CHECK (status IN ('REQUESTED', 'BILLED', 'PAID', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED')),
  CONSTRAINT ck_order_items_qty CHECK (qty > 0)
);
CREATE INDEX ix_order_items_kind_status ON order_items (item_kind, status);

-- Stock is counted per batch per place (moved here from the Store so the ledger owns what it
-- counts, D-043). The Store adds its own columns later.
CREATE TABLE batches (
  id            BIGINT         NOT NULL AUTO_INCREMENT,
  item_id       BIGINT         NOT NULL,
  batch_no      VARCHAR(40)    NOT NULL,
  expiry_date   DATE           NULL,
  mrp           DECIMAL(12, 2) NULL,
  purchase_rate DECIMAL(12, 2) NULL,
  created_at    DATETIME(3)    NOT NULL,
  created_by    BIGINT         NOT NULL,
  CONSTRAINT pk_batches PRIMARY KEY (id),
  CONSTRAINT uk_batches_item_no UNIQUE (item_id, batch_no),
  CONSTRAINT fk_batches_item FOREIGN KEY (item_id) REFERENCES items (id),
  CONSTRAINT fk_batches_created_by FOREIGN KEY (created_by) REFERENCES users (id)
);

-- Every in and out (append-only); the balance below is only changed together with a row here.
CREATE TABLE stock_movements (
  id            BIGINT         NOT NULL AUTO_INCREMENT,
  at            DATETIME(3)    NOT NULL,
  business_date DATE           NOT NULL,
  item_id       BIGINT         NOT NULL,
  batch_id      BIGINT         NOT NULL,
  location_id   BIGINT         NOT NULL,
  type          VARCHAR(14)    NOT NULL,
  qty_in        DECIMAL(12, 2) NOT NULL DEFAULT 0,
  qty_out       DECIMAL(12, 2) NOT NULL DEFAULT 0,
  balance_after DECIMAL(12, 2) NOT NULL,
  ref_type      VARCHAR(30)    NULL,
  ref_id        BIGINT         NULL,
  user_id       BIGINT         NOT NULL,
  reason        VARCHAR(200)   NULL,
  CONSTRAINT pk_stock_movements PRIMARY KEY (id),
  CONSTRAINT fk_stock_movements_item FOREIGN KEY (item_id) REFERENCES items (id),
  CONSTRAINT fk_stock_movements_batch FOREIGN KEY (batch_id) REFERENCES batches (id),
  CONSTRAINT fk_stock_movements_location FOREIGN KEY (location_id) REFERENCES stock_locations (id),
  CONSTRAINT fk_stock_movements_user FOREIGN KEY (user_id) REFERENCES users (id),
  CONSTRAINT fk_stock_movements_business_date FOREIGN KEY (business_date) REFERENCES business_days (business_date),
  CONSTRAINT ck_stock_movements_type CHECK (type IN ('GRN', 'TRANSFER_OUT', 'TRANSFER_IN', 'SALE', 'RETURN', 'IP_ISSUE', 'IP_RETURN', 'LAB_USE', 'ADJUSTMENT', 'EXPIRY')),
  CONSTRAINT ck_stock_movements_qty CHECK (qty_in >= 0 AND qty_out >= 0 AND (qty_in > 0) <> (qty_out > 0)),
  CONSTRAINT ck_stock_movements_balance CHECK (balance_after >= 0)
);
CREATE INDEX ix_stock_movements_batch_place ON stock_movements (batch_id, location_id, id);
CREATE INDEX ix_stock_movements_ref ON stock_movements (ref_type, ref_id);

CREATE TABLE stock_balances (
  batch_id    BIGINT         NOT NULL,
  location_id BIGINT         NOT NULL,
  item_id     BIGINT         NOT NULL,
  qty         DECIMAL(12, 2) NOT NULL DEFAULT 0,
  CONSTRAINT pk_stock_balances PRIMARY KEY (batch_id, location_id),
  CONSTRAINT fk_stock_balances_batch FOREIGN KEY (batch_id) REFERENCES batches (id),
  CONSTRAINT fk_stock_balances_location FOREIGN KEY (location_id) REFERENCES stock_locations (id),
  CONSTRAINT fk_stock_balances_item FOREIGN KEY (item_id) REFERENCES items (id),
  CONSTRAINT ck_stock_balances_qty CHECK (qty >= 0)
);
CREATE INDEX ix_stock_balances_item_place ON stock_balances (item_id, location_id);

-- Shift rules the Owner may change (K13, K15 §5). The shift timings are not confirmed yet.
-- op.registrationFee is deliberately absent: the amount is not agreed (Q-10), so no fee is taken.
INSERT INTO settings (setting_key, module, value) VALUES
  ('shift.defaultFloat', 'shifts', CAST('"1000"' AS JSON)),
  ('shift.varianceTolerance', 'shifts', CAST('"50"' AS JSON)),
  ('shift.denominations', 'shifts', CAST('"500,200,100,50,20,10,5,2,1"' AS JSON)),
  ('shift.slots', 'shifts', CAST('"Morning 08-14,Evening 14-20,Night 20-08"' AS JSON));

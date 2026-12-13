-- Phase 5 Store, slice 2 (docs/modules/05-store.md §6, D-046): place staff, stock requests with
-- "On the way", place use, and batch quarantine.

-- Who works at which place: a user asks for and uses stock only for their own place (K09 §4).
CREATE TABLE place_members (
  location_id BIGINT      NOT NULL,
  user_id     BIGINT      NOT NULL,
  added_at    DATETIME(3) NOT NULL,
  added_by    BIGINT      NOT NULL,
  CONSTRAINT pk_place_members PRIMARY KEY (location_id, user_id),
  CONSTRAINT fk_place_members_location FOREIGN KEY (location_id) REFERENCES stock_locations (id),
  CONSTRAINT fk_place_members_user FOREIGN KEY (user_id) REFERENCES users (id),
  CONSTRAINT fk_place_members_by FOREIGN KEY (added_by) REFERENCES users (id)
);
CREATE INDEX ix_place_members_user ON place_members (user_id);

CREATE TABLE stock_requests (
  id              BIGINT       NOT NULL AUTO_INCREMENT,
  request_no      VARCHAR(16)  NOT NULL,
  location_id     BIGINT       NOT NULL,
  status          VARCHAR(10)  NOT NULL,
  note            VARCHAR(200) NULL,
  answer          VARCHAR(200) NULL,
  receiver_name   VARCHAR(100) NULL,
  requested_at    DATETIME(3)  NOT NULL,
  requested_by    BIGINT       NOT NULL,
  issued_at       DATETIME(3)  NULL,
  issued_by       BIGINT       NULL,
  received_at     DATETIME(3)  NULL,
  received_by     BIGINT       NULL,
  business_date   DATE         NOT NULL,
  version         INT          NOT NULL DEFAULT 0,
  CONSTRAINT pk_stock_requests PRIMARY KEY (id),
  CONSTRAINT uk_stock_requests_no UNIQUE (request_no),
  CONSTRAINT fk_stock_requests_location FOREIGN KEY (location_id) REFERENCES stock_locations (id),
  CONSTRAINT fk_stock_requests_by FOREIGN KEY (requested_by) REFERENCES users (id),
  CONSTRAINT fk_stock_requests_issued_by FOREIGN KEY (issued_by) REFERENCES users (id),
  CONSTRAINT fk_stock_requests_received_by FOREIGN KEY (received_by) REFERENCES users (id),
  CONSTRAINT fk_stock_requests_date FOREIGN KEY (business_date) REFERENCES business_days (business_date),
  CONSTRAINT ck_stock_requests_status CHECK (status IN ('REQUESTED', 'ISSUED', 'RECEIVED', 'SHORT',
    'RESOLVED', 'REJECTED', 'CANCELLED'))
);
CREATE INDEX ix_stock_requests_status ON stock_requests (status, id);
CREATE INDEX ix_stock_requests_place ON stock_requests (location_id, id);

CREATE TABLE stock_request_lines (
  id           BIGINT         NOT NULL AUTO_INCREMENT,
  request_id   BIGINT         NOT NULL,
  line_no      INT            NOT NULL,
  item_id      BIGINT         NOT NULL,
  asked_qty    DECIMAL(12, 2) NOT NULL,
  CONSTRAINT pk_stock_request_lines PRIMARY KEY (id),
  CONSTRAINT uk_stock_request_lines_no UNIQUE (request_id, line_no),
  CONSTRAINT uk_stock_request_lines_item UNIQUE (request_id, item_id),
  CONSTRAINT fk_stock_request_lines_request FOREIGN KEY (request_id) REFERENCES stock_requests (id),
  CONSTRAINT fk_stock_request_lines_item FOREIGN KEY (item_id) REFERENCES items (id),
  CONSTRAINT ck_stock_request_lines_qty CHECK (asked_qty > 0)
);

-- What the store actually sent, batch by batch (first expiry first), and what arrived.
CREATE TABLE stock_request_issues (
  id            BIGINT         NOT NULL AUTO_INCREMENT,
  request_id    BIGINT         NOT NULL,
  item_id       BIGINT         NOT NULL,
  batch_id      BIGINT         NOT NULL,
  issued_qty    DECIMAL(12, 2) NOT NULL,
  received_qty  DECIMAL(12, 2) NULL,
  CONSTRAINT pk_stock_request_issues PRIMARY KEY (id),
  CONSTRAINT uk_stock_request_issues UNIQUE (request_id, batch_id),
  CONSTRAINT fk_stock_request_issues_request FOREIGN KEY (request_id) REFERENCES stock_requests (id),
  CONSTRAINT fk_stock_request_issues_item FOREIGN KEY (item_id) REFERENCES items (id),
  CONSTRAINT fk_stock_request_issues_batch FOREIGN KEY (batch_id) REFERENCES batches (id),
  CONSTRAINT ck_stock_request_issues_qty CHECK (issued_qty > 0)
);

-- A quarantined batch is never sold, sent or issued (K09 §7); the reason is audited.
ALTER TABLE batches ADD COLUMN quarantined BOOLEAN NOT NULL DEFAULT FALSE;

-- Two new movement kinds, added at the end (the type list is frozen otherwise): use at a place and
-- return to the supplier; the column widens to fit them. One change per statement (TiDB refuses
-- a column change and a constraint in one ALTER).
ALTER TABLE stock_movements DROP CHECK ck_stock_movements_type;
ALTER TABLE stock_movements MODIFY COLUMN type VARCHAR(16) NOT NULL;
ALTER TABLE stock_movements ADD CONSTRAINT ck_stock_movements_type CHECK (type IN ('GRN',
  'TRANSFER_OUT', 'TRANSFER_IN', 'SALE', 'RETURN', 'IP_ISSUE', 'IP_RETURN', 'LAB_USE', 'ADJUSTMENT',
  'EXPIRY', 'PLACE_USE', 'SUPPLIER_RETURN'));

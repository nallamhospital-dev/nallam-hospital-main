-- Closing Phase 5 (D-048): credit / emergency bills, GRN drafts and GRN documents.

-- K07 §3: an unpaid balance may stand as CREDIT (owner approves) or EMERGENCY (owner is told).
ALTER TABLE bills ADD COLUMN credit_type VARCHAR(10) NULL;
ALTER TABLE bills ADD COLUMN credit_reason VARCHAR(200) NULL;
ALTER TABLE bills ADD COLUMN credit_status VARCHAR(10) NULL;
ALTER TABLE bills ADD COLUMN credit_approval_id BIGINT NULL;

-- A receive-stock screen saved half-way. Kept as the screen's own data; it never touches stock,
-- takes no number and is deleted when the bill is posted.
CREATE TABLE grn_drafts (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  created_by  BIGINT       NOT NULL,
  title       VARCHAR(120) NOT NULL,
  payload     JSON         NOT NULL,
  updated_at  DATETIME(3)  NOT NULL,
  CONSTRAINT pk_grn_drafts PRIMARY KEY (id),
  CONSTRAINT fk_grn_drafts_by FOREIGN KEY (created_by) REFERENCES users (id)
);
CREATE INDEX ix_grn_drafts_by ON grn_drafts (created_by, updated_at);

-- Invoice copies and delivery photos; uploading one later never changes stock (K09 §3).
CREATE TABLE grn_files (
  grn_id      BIGINT      NOT NULL,
  file_id     BIGINT      NOT NULL,
  kind        VARCHAR(8)  NOT NULL,
  uploaded_at DATETIME(3) NOT NULL,
  uploaded_by BIGINT      NOT NULL,
  CONSTRAINT pk_grn_files PRIMARY KEY (grn_id, file_id),
  CONSTRAINT fk_grn_files_grn FOREIGN KEY (grn_id) REFERENCES grns (id),
  CONSTRAINT fk_grn_files_file FOREIGN KEY (file_id) REFERENCES files (id),
  CONSTRAINT fk_grn_files_by FOREIGN KEY (uploaded_by) REFERENCES users (id),
  CONSTRAINT ck_grn_files_kind CHECK (kind IN ('INVOICE', 'PHOTO'))
);

-- Collection and day-closing views read payments by business date.
CREATE INDEX ix_payments_day ON payments (business_date, user_id);

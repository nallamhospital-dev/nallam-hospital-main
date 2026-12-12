-- Master lists (Phase 3, docs/modules/03-masters.md, D-036). Masters are never deleted, only
-- switched off. Every price lives in tariff, and every rate a tariff row has ever had is kept in
-- tariff_history, so a price can be traced and old bills (which copy the rate) never change.
-- Nothing hospital-specific is seeded except the bed categories and the stock places, which are
-- structure: the demo's doctors and prices are fictional and its two price lists disagree (C-1).

CREATE TABLE departments (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  code        VARCHAR(4)   NOT NULL,
  name        VARCHAR(80)  NOT NULL,
  active      BOOLEAN      NOT NULL DEFAULT TRUE,
  updated_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by  BIGINT       NULL,
  version     INT          NOT NULL DEFAULT 0,
  CONSTRAINT pk_departments PRIMARY KEY (id),
  CONSTRAINT uk_departments_code UNIQUE (code),
  CONSTRAINT uk_departments_name UNIQUE (name),
  CONSTRAINT fk_departments_updated_by FOREIGN KEY (updated_by) REFERENCES users (id)
);

CREATE TABLE tariff (
  id            BIGINT         NOT NULL AUTO_INCREMENT,
  code          VARCHAR(24)    NOT NULL,
  name          VARCHAR(120)   NOT NULL,
  category      VARCHAR(20)    NOT NULL,
  charge_group  VARCHAR(20)    NOT NULL,
  rate          DECIMAL(12,2)  NOT NULL,
  unit          VARCHAR(8)     NOT NULL DEFAULT 'EACH',
  op_allowed    BOOLEAN        NOT NULL DEFAULT TRUE,
  ip_allowed    BOOLEAN        NOT NULL DEFAULT TRUE,
  non_payable   BOOLEAN        NOT NULL DEFAULT FALSE,
  active        BOOLEAN        NOT NULL DEFAULT TRUE,
  updated_at    DATETIME(3)    NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by    BIGINT         NULL,
  version       INT            NOT NULL DEFAULT 0,
  CONSTRAINT pk_tariff PRIMARY KEY (id),
  CONSTRAINT uk_tariff_code UNIQUE (code),
  CONSTRAINT fk_tariff_updated_by FOREIGN KEY (updated_by) REFERENCES users (id),
  CONSTRAINT ck_tariff_rate CHECK (rate >= 0),
  CONSTRAINT ck_tariff_unit CHECK (unit IN ('EACH', 'HOUR', 'DAY')),
  CONSTRAINT ck_tariff_category CHECK (category IN ('CONSULTATION', 'INVESTIGATION', 'PROCEDURE', 'OT',
    'NURSING_SERVICE', 'OTHER', 'LAB', 'BED', 'NURSING'))
);
CREATE INDEX ix_tariff_category ON tariff (category);

CREATE TABLE tariff_history (
  id          BIGINT         NOT NULL AUTO_INCREMENT,
  tariff_id   BIGINT         NOT NULL,
  version     INT            NOT NULL,
  old_rate    DECIMAL(12,2)  NULL,
  new_rate    DECIMAL(12,2)  NOT NULL,
  reason      VARCHAR(200)   NULL,
  changed_at  DATETIME(3)    NOT NULL,
  changed_by  BIGINT         NOT NULL,
  CONSTRAINT pk_tariff_history PRIMARY KEY (id),
  CONSTRAINT fk_tariff_history_tariff FOREIGN KEY (tariff_id) REFERENCES tariff (id),
  CONSTRAINT fk_tariff_history_changed_by FOREIGN KEY (changed_by) REFERENCES users (id)
);
CREATE INDEX ix_tariff_history_tariff ON tariff_history (tariff_id, changed_at);

CREATE TABLE doctors (
  id                     BIGINT        NOT NULL AUTO_INCREMENT,
  user_id                BIGINT        NULL,
  department_id          BIGINT        NOT NULL,
  name                   VARCHAR(100)  NOT NULL,
  qualification          VARCHAR(100)  NULL,
  registration_no        VARCHAR(40)   NULL,
  room                   VARCHAR(20)   NULL,
  phone                  VARCHAR(20)   NULL,
  fee_new_tariff_id      BIGINT        NOT NULL,
  fee_revisit_tariff_id  BIGINT        NOT NULL,
  ip_visit_tariff_id     BIGINT        NOT NULL,
  active                 BOOLEAN       NOT NULL DEFAULT TRUE,
  updated_at             DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by             BIGINT        NULL,
  version                INT           NOT NULL DEFAULT 0,
  CONSTRAINT pk_doctors PRIMARY KEY (id),
  CONSTRAINT uk_doctors_user UNIQUE (user_id),
  CONSTRAINT fk_doctors_user FOREIGN KEY (user_id) REFERENCES users (id),
  CONSTRAINT fk_doctors_department FOREIGN KEY (department_id) REFERENCES departments (id),
  CONSTRAINT fk_doctors_fee_new FOREIGN KEY (fee_new_tariff_id) REFERENCES tariff (id),
  CONSTRAINT fk_doctors_fee_revisit FOREIGN KEY (fee_revisit_tariff_id) REFERENCES tariff (id),
  CONSTRAINT fk_doctors_ip_visit FOREIGN KEY (ip_visit_tariff_id) REFERENCES tariff (id),
  CONSTRAINT fk_doctors_updated_by FOREIGN KEY (updated_by) REFERENCES users (id)
);

CREATE TABLE doctor_schedules (
  doctor_id   BIGINT   NOT NULL,
  weekday     TINYINT  NOT NULL,
  start_time  TIME     NOT NULL,
  end_time    TIME     NOT NULL,
  CONSTRAINT pk_doctor_schedules PRIMARY KEY (doctor_id, weekday),
  CONSTRAINT fk_doctor_schedules_doctor FOREIGN KEY (doctor_id) REFERENCES doctors (id),
  CONSTRAINT ck_doctor_schedules_weekday CHECK (weekday BETWEEN 0 AND 6)
);

-- Rates per bed category (K06 §3) are tariff rows; they are left empty until the hospital sets
-- them because the K06 figures are demo values still to be confirmed.
CREATE TABLE bed_categories (
  code               VARCHAR(16)    NOT NULL,
  label              VARCHAR(40)    NOT NULL,
  sort_order         INT            NOT NULL,
  bed_tariff_id      BIGINT         NULL,
  nursing_tariff_id  BIGINT         NULL,
  suggested_advance  DECIMAL(12,2)  NULL,
  CONSTRAINT pk_bed_categories PRIMARY KEY (code),
  CONSTRAINT fk_bed_categories_bed FOREIGN KEY (bed_tariff_id) REFERENCES tariff (id),
  CONSTRAINT fk_bed_categories_nursing FOREIGN KEY (nursing_tariff_id) REFERENCES tariff (id)
);
INSERT INTO bed_categories (code, label, sort_order) VALUES
  ('GENERAL', 'General ward', 1),
  ('SEMI_PRIVATE', 'Semi-private', 2),
  ('PRIVATE', 'Private room', 3),
  ('ICU', 'ICU', 4);

CREATE TABLE wards (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  code        VARCHAR(16)  NOT NULL,
  name        VARCHAR(80)  NOT NULL,
  category    VARCHAR(16)  NOT NULL,
  floor       VARCHAR(40)  NULL,
  active      BOOLEAN      NOT NULL DEFAULT TRUE,
  updated_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by  BIGINT       NULL,
  version     INT          NOT NULL DEFAULT 0,
  CONSTRAINT pk_wards PRIMARY KEY (id),
  CONSTRAINT uk_wards_code UNIQUE (code),
  CONSTRAINT fk_wards_category FOREIGN KEY (category) REFERENCES bed_categories (code),
  CONSTRAINT fk_wards_updated_by FOREIGN KEY (updated_by) REFERENCES users (id)
);

CREATE TABLE beds (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  ward_id     BIGINT       NOT NULL,
  code        VARCHAR(16)  NOT NULL,
  active      BOOLEAN      NOT NULL DEFAULT TRUE,
  updated_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by  BIGINT       NULL,
  CONSTRAINT pk_beds PRIMARY KEY (id),
  CONSTRAINT uk_beds_code UNIQUE (code),
  CONSTRAINT fk_beds_ward FOREIGN KEY (ward_id) REFERENCES wards (id),
  CONSTRAINT fk_beds_updated_by FOREIGN KEY (updated_by) REFERENCES users (id)
);

-- Item types follow K09 §2 (the ER draft's SURGICAL / LAB_KIT names are superseded). Expiry, MRP
-- and purchase rate belong to batches (Phase 5), never to the item.
CREATE TABLE items (
  id               BIGINT         NOT NULL AUTO_INCREMENT,
  code             VARCHAR(16)    NULL,
  item_type        VARCHAR(12)    NOT NULL,
  brand_name       VARCHAR(120)   NOT NULL,
  name_key         VARCHAR(160)   NOT NULL,
  generic_name     VARCHAR(160)   NULL,
  composition      VARCHAR(200)   NULL,
  strength         VARCHAR(40)    NULL,
  form             VARCHAR(30)    NULL,
  manufacturer     VARCHAR(100)   NULL,
  category         VARCHAR(60)    NULL,
  unit             VARCHAR(20)    NOT NULL,
  pack_size        VARCHAR(40)    NULL,
  purchase_unit    VARCHAR(40)    NULL,
  conversion       INT            NOT NULL DEFAULT 1,
  hsn_code         VARCHAR(10)    NULL,
  gst_pct          DECIMAL(5,2)   NOT NULL DEFAULT 0,
  reorder_level    DECIMAL(12,3)  NOT NULL DEFAULT 0,
  min_stock_level  DECIMAL(12,3)  NOT NULL DEFAULT 0,
  storage          VARCHAR(80)    NULL,
  barcode          VARCHAR(40)    NULL,
  active           BOOLEAN        NOT NULL DEFAULT TRUE,
  created_at       DATETIME(3)    NOT NULL,
  created_by       BIGINT         NOT NULL,
  updated_at       DATETIME(3)    NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by       BIGINT         NULL,
  version          INT            NOT NULL DEFAULT 0,
  CONSTRAINT pk_items PRIMARY KEY (id),
  CONSTRAINT uk_items_code UNIQUE (code),
  CONSTRAINT uk_items_name_key UNIQUE (name_key),
  CONSTRAINT fk_items_created_by FOREIGN KEY (created_by) REFERENCES users (id),
  CONSTRAINT fk_items_updated_by FOREIGN KEY (updated_by) REFERENCES users (id),
  CONSTRAINT ck_items_type CHECK (item_type IN ('MEDICINE', 'CONSUMABLE', 'LAB', 'GENERAL')),
  CONSTRAINT ck_items_conversion CHECK (conversion >= 1)
);
CREATE INDEX ix_items_type ON items (item_type);

CREATE TABLE suppliers (
  id               BIGINT        NOT NULL AUTO_INCREMENT,
  code             VARCHAR(16)   NULL,
  name             VARCHAR(120)  NOT NULL,
  contact_person   VARCHAR(100)  NOT NULL,
  phone            VARCHAR(20)   NOT NULL,
  email            VARCHAR(120)  NULL,
  address          VARCHAR(300)  NOT NULL,
  gst_number       CHAR(15)      NOT NULL,
  drug_licence_no  VARCHAR(60)   NULL,
  status           VARCHAR(8)    NOT NULL DEFAULT 'ACTIVE',
  remarks          VARCHAR(200)  NULL,
  created_at       DATETIME(3)   NOT NULL,
  created_by       BIGINT        NOT NULL,
  updated_at       DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by       BIGINT        NULL,
  version          INT           NOT NULL DEFAULT 0,
  CONSTRAINT pk_suppliers PRIMARY KEY (id),
  CONSTRAINT uk_suppliers_code UNIQUE (code),
  CONSTRAINT uk_suppliers_gst UNIQUE (gst_number),
  CONSTRAINT fk_suppliers_created_by FOREIGN KEY (created_by) REFERENCES users (id),
  CONSTRAINT fk_suppliers_updated_by FOREIGN KEY (updated_by) REFERENCES users (id),
  CONSTRAINT ck_suppliers_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

-- The places of K01 §5. Only the Central Store receives stock from suppliers (K09).
CREATE TABLE stock_locations (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  code        VARCHAR(20)  NOT NULL,
  name        VARCHAR(60)  NOT NULL,
  type        VARCHAR(10)  NOT NULL,
  note        VARCHAR(120) NULL,
  sort_order  INT          NOT NULL,
  active      BOOLEAN      NOT NULL DEFAULT TRUE,
  CONSTRAINT pk_stock_locations PRIMARY KEY (id),
  CONSTRAINT uk_stock_locations_code UNIQUE (code),
  CONSTRAINT ck_stock_locations_type CHECK (type IN ('STORE', 'PHARMACY', 'WARD', 'DEPT', 'TRANSIT'))
);
INSERT INTO stock_locations (code, name, type, note, sort_order) VALUES
  ('CENTRAL_STORE', 'Central Store', 'STORE', 'The only door for supplier stock', 1),
  ('PHARMACY', 'Pharmacy', 'PHARMACY', 'Sells to patients, issues ward indents', 2),
  ('WARDS', 'Wards', 'WARD', 'Use recorded against a patient', 3),
  ('ICU', 'ICU', 'WARD', NULL, 4),
  ('OT', 'Operation Theatre', 'WARD', NULL, 5),
  ('LAB', 'Laboratory', 'DEPT', 'Lab items use the lab ledger', 6),
  ('FRONT_OFFICE', 'Front Office', 'DEPT', NULL, 7),
  ('HOUSEKEEPING', 'Housekeeping', 'DEPT', 'Direct hand-over, named receiver', 8),
  ('SERVICE_COUNTER', 'Service Counter', 'DEPT', NULL, 9),
  ('IN_TRANSIT', 'On the way', 'TRANSIT', 'Holds stock until the receiving place confirms', 10);

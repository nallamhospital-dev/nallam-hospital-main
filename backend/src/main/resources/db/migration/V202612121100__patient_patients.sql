-- Patient registry (Phase 2, docs/modules/02-patient.md, K04). One row per person for life; the
-- Patient ID (uhid) is never changed or reused. name_key is the trimmed lower-case name for search
-- and the duplicate check; mobile numbers are kept as their 10 digits (+91 is added on screen).
CREATE TABLE patients (
  id                      BIGINT        NOT NULL AUTO_INCREMENT,
  uhid                    VARCHAR(16)   NOT NULL,
  full_name               VARCHAR(100)  NOT NULL,
  name_key                VARCHAR(100)  NOT NULL,
  gender                  CHAR(1)       NOT NULL,
  dob                     DATE          NOT NULL,
  dob_estimated           BOOLEAN       NOT NULL DEFAULT FALSE,
  mobile                  CHAR(10)      NOT NULL,
  alt_mobile              CHAR(10)      NULL,
  email                   VARCHAR(120)  NULL,
  address                 VARCHAR(200)  NULL,
  city                    VARCHAR(60)   NULL,
  pincode                 CHAR(6)       NULL,
  guardian_name           VARCHAR(100)  NULL,
  blood_group             VARCHAR(3)    NULL,
  allergies               VARCHAR(200)  NULL,
  whatsapp_consent        BOOLEAN       NOT NULL DEFAULT TRUE,
  registration_fee_status VARCHAR(16)   NOT NULL DEFAULT 'NOT_APPLICABLE',
  registered_at           DATETIME(3)   NOT NULL,
  registered_by           BIGINT        NOT NULL,
  active                  BOOLEAN       NOT NULL DEFAULT TRUE,
  updated_at              DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by              BIGINT        NULL,
  version                 INT           NOT NULL DEFAULT 0,
  CONSTRAINT pk_patients PRIMARY KEY (id),
  CONSTRAINT uk_patients_uhid UNIQUE (uhid),
  CONSTRAINT fk_patients_registered_by FOREIGN KEY (registered_by) REFERENCES users (id),
  CONSTRAINT fk_patients_updated_by FOREIGN KEY (updated_by) REFERENCES users (id),
  CONSTRAINT ck_patients_gender CHECK (gender IN ('M', 'F', 'O')),
  CONSTRAINT ck_patients_fee_status CHECK (registration_fee_status IN ('NOT_APPLICABLE', 'DUE', 'PAID'))
);
CREATE INDEX ix_patients_mobile ON patients (mobile);
CREATE INDEX ix_patients_name_key ON patients (name_key);
CREATE INDEX ix_patients_registered_at ON patients (registered_at);

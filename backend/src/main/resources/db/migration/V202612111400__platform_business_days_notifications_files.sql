-- Step 1.8 (01-platform §4.8–4.10): business days, notifications for the bell, uploaded files.

-- One row per business day. Phase 1 opens a day at the first action after the start hour; closing
-- a day belongs to the counters' closing flow (Phase 4).
CREATE TABLE business_days (
  business_date DATE        NOT NULL,
  opened_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  closed_at     DATETIME(3) NULL,
  closed_by     BIGINT      NULL,
  CONSTRAINT pk_business_days PRIMARY KEY (business_date),
  CONSTRAINT fk_business_days_closed_by FOREIGN KEY (closed_by) REFERENCES users (id)
);

-- A message for the bell. Who sees it: the roles in notification_roles, or the one user in
-- target_user_id; holders of alerts.all see every message. ref_* point at the work it is about.
CREATE TABLE notifications (
  id             BIGINT       NOT NULL AUTO_INCREMENT,
  type           VARCHAR(60)  NOT NULL,
  severity       VARCHAR(10)  NOT NULL,
  title          VARCHAR(150) NOT NULL,
  message        VARCHAR(500) NOT NULL,
  target_user_id BIGINT       NULL,
  ref_type       VARCHAR(40)  NULL,
  ref_id         VARCHAR(60)  NULL,
  performed_by   BIGINT       NULL,
  closed_at      DATETIME(3)  NULL,
  created_at     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  CONSTRAINT pk_notifications PRIMARY KEY (id),
  CONSTRAINT ck_notifications_severity CHECK (severity IN ('info', 'success', 'warning', 'critical')),
  CONSTRAINT fk_notifications_target_user FOREIGN KEY (target_user_id) REFERENCES users (id),
  CONSTRAINT fk_notifications_performed_by FOREIGN KEY (performed_by) REFERENCES users (id)
);
CREATE INDEX ix_notifications_created ON notifications (created_at);
CREATE INDEX ix_notifications_ref ON notifications (type, ref_id);

CREATE TABLE notification_roles (
  notification_id BIGINT NOT NULL,
  role_id         BIGINT NOT NULL,
  CONSTRAINT pk_notification_roles PRIMARY KEY (notification_id, role_id),
  CONSTRAINT fk_notification_roles_notification FOREIGN KEY (notification_id) REFERENCES notifications (id),
  CONSTRAINT fk_notification_roles_role FOREIGN KEY (role_id) REFERENCES roles (id)
);
CREATE INDEX ix_notification_roles_role ON notification_roles (role_id);

CREATE TABLE notification_reads (
  notification_id BIGINT      NOT NULL,
  user_id         BIGINT      NOT NULL,
  read_at         DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  CONSTRAINT pk_notification_reads PRIMARY KEY (notification_id, user_id),
  CONSTRAINT fk_notification_reads_notification FOREIGN KEY (notification_id) REFERENCES notifications (id),
  CONSTRAINT fk_notification_reads_user FOREIGN KEY (user_id) REFERENCES users (id)
);

-- Uploaded files: the bytes live under FILE_STORAGE_PATH, never in the database (docs/ai/12).
CREATE TABLE files (
  id           BIGINT       NOT NULL AUTO_INCREMENT,
  public_id    CHAR(32)     NOT NULL,
  name         VARCHAR(200) NOT NULL,
  mime_type    VARCHAR(100) NOT NULL,
  size_bytes   BIGINT       NOT NULL,
  sha256       CHAR(64)     NOT NULL,
  storage_path VARCHAR(255) NOT NULL,
  category     VARCHAR(40)  NOT NULL,
  ref_type     VARCHAR(40)  NULL,
  ref_id       VARCHAR(60)  NULL,
  uploaded_by  BIGINT       NOT NULL,
  uploaded_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  CONSTRAINT pk_files PRIMARY KEY (id),
  CONSTRAINT uk_files_public_id UNIQUE (public_id),
  CONSTRAINT ck_files_size CHECK (size_bytes > 0),
  CONSTRAINT fk_files_uploaded_by FOREIGN KEY (uploaded_by) REFERENCES users (id)
);

-- users.signature_file_id exists since V202612102301; it can point at its file only now.
ALTER TABLE users ADD CONSTRAINT fk_users_signature_file FOREIGN KEY (signature_file_id) REFERENCES files (id);

INSERT INTO settings (setting_key, module, value) VALUES
  ('files.maxSizeMB', 'platform', CAST('5' AS JSON)),
  ('hospital.logoFileId', 'platform', JSON_QUOTE('')),
  ('pharmacy.businessDayStartHour', 'platform', CAST('0' AS JSON));

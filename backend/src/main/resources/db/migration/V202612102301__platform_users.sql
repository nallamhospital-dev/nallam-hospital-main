-- Staff accounts and their sign-in security state (01-platform §6, docs/ai/07, D-022).
-- Accounts are disabled, never deleted: the audit history must keep a name.

CREATE TABLE users (
  id                   BIGINT        NOT NULL AUTO_INCREMENT,
  username             VARCHAR(20)   NOT NULL,
  full_name            VARCHAR(100)  NOT NULL,
  role_id              BIGINT        NOT NULL,
  status               VARCHAR(16)   NOT NULL,
  password_hash        VARCHAR(255)  NOT NULL,
  password_changed_at  DATETIME(3)   NOT NULL,
  must_change_password BOOLEAN       NOT NULL,
  failed_count         INT           NOT NULL DEFAULT 0,
  lock_count           INT           NOT NULL DEFAULT 0,
  locked_until         DATETIME(3)   NULL,
  mfa_secret_enc       VARBINARY(128) NULL,
  mfa_enabled_at       DATETIME(3)   NULL,
  mfa_last_step        BIGINT        NULL,
  last_login_at        DATETIME(3)   NULL,
  last_login_ip        VARCHAR(45)   NULL,
  designation          VARCHAR(60)   NULL,
  phone                VARCHAR(20)   NULL,
  qualification        VARCHAR(100)  NULL,
  council_reg_no       VARCHAR(40)   NULL,
  signatory            BOOLEAN       NOT NULL DEFAULT FALSE,
  signature_file_id    BIGINT        NULL,
  created_at           DATETIME(3)   NOT NULL,
  created_by           BIGINT        NULL,
  updated_at           DATETIME(3)   NOT NULL,
  updated_by           BIGINT        NULL,
  version              INT           NOT NULL DEFAULT 0,
  CONSTRAINT pk_users PRIMARY KEY (id),
  CONSTRAINT uk_users_username UNIQUE (username),
  CONSTRAINT fk_users_role_id FOREIGN KEY (role_id) REFERENCES roles (id),
  CONSTRAINT ck_users_status CHECK (status IN ('ACTIVE', 'LOCKED', 'DISABLED')),
  CONSTRAINT ck_users_username CHECK (REGEXP_LIKE(username, '^[a-z][a-z0-9._]{2,19}$', 'c'))
);
CREATE INDEX ix_users_role_id ON users (role_id);

-- The last 5 password hashes of each user, so a recent password cannot be chosen again (P-2).
CREATE TABLE password_history (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  user_id       BIGINT       NOT NULL,
  password_hash VARCHAR(255) NOT NULL,
  created_at    DATETIME(3)  NOT NULL,
  CONSTRAINT pk_password_history PRIMARY KEY (id),
  CONSTRAINT fk_password_history_user_id FOREIGN KEY (user_id) REFERENCES users (id)
);
CREATE INDEX ix_password_history_user_id ON password_history (user_id, id);

-- Single-use two-step recovery codes; only a keyed hash is stored.
CREATE TABLE mfa_recovery_codes (
  id         BIGINT      NOT NULL AUTO_INCREMENT,
  user_id    BIGINT      NOT NULL,
  code_hash  CHAR(64)    NOT NULL,
  created_at DATETIME(3) NOT NULL,
  used_at    DATETIME(3) NULL,
  CONSTRAINT pk_mfa_recovery_codes PRIMARY KEY (id),
  CONSTRAINT uk_mfa_recovery_codes_code UNIQUE (user_id, code_hash),
  CONSTRAINT fk_mfa_recovery_codes_user_id FOREIGN KEY (user_id) REFERENCES users (id)
);

-- Networks (IPv4 /24, IPv6 /64) each Owner/Admin has signed in from; a new one alerts the Owner.
CREATE TABLE known_sign_in_networks (
  id             BIGINT      NOT NULL AUTO_INCREMENT,
  user_id        BIGINT      NOT NULL,
  network_prefix VARCHAR(64) NOT NULL,
  first_seen_at  DATETIME(3) NOT NULL,
  CONSTRAINT pk_known_sign_in_networks PRIMARY KEY (id),
  CONSTRAINT uk_known_sign_in_networks UNIQUE (user_id, network_prefix),
  CONSTRAINT fk_known_sign_in_networks_user_id FOREIGN KEY (user_id) REFERENCES users (id)
);

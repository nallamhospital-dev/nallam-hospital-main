-- Where staff may sign in from (01-platform §4.1 steps 5–6, P-8, P-9; K01 §8; K15 §1).
-- Production starts with no allowed network: the Owner signs in from anywhere and adds them.

CREATE TABLE allowed_networks (
  id         BIGINT       NOT NULL AUTO_INCREMENT,
  cidr       VARCHAR(64)  NOT NULL,
  label      VARCHAR(100) NOT NULL,
  active     BOOLEAN      NOT NULL DEFAULT TRUE,
  created_at DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  created_by BIGINT       NULL,
  updated_at DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT       NULL,
  version    INT          NOT NULL DEFAULT 0,
  CONSTRAINT pk_allowed_networks PRIMARY KEY (id),
  CONSTRAINT uk_allowed_networks_cidr UNIQUE (cidr)
);

-- device_key_hash is the SHA-256 (hex) of the 256-bit secret kept in that computer's cookie.
CREATE TABLE workstations (
  id              BIGINT       NOT NULL AUTO_INCREMENT,
  code            VARCHAR(16)  NOT NULL,
  name            VARCHAR(100) NOT NULL,
  location        VARCHAR(100) NULL,
  device_key_hash CHAR(64)     NULL,
  active          BOOLEAN      NOT NULL DEFAULT TRUE,
  created_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  created_by      BIGINT       NULL,
  updated_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by      BIGINT       NULL,
  version         INT          NOT NULL DEFAULT 0,
  CONSTRAINT pk_workstations PRIMARY KEY (id),
  CONSTRAINT uk_workstations_code UNIQUE (code),
  CONSTRAINT uk_workstations_device_key_hash UNIQUE (device_key_hash)
);

CREATE TABLE workstation_roles (
  workstation_id BIGINT      NOT NULL,
  role_id        BIGINT      NOT NULL,
  created_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  created_by     BIGINT      NULL,
  CONSTRAINT pk_workstation_roles PRIMARY KEY (workstation_id, role_id),
  CONSTRAINT fk_workstation_roles_workstation_id FOREIGN KEY (workstation_id) REFERENCES workstations (id),
  CONSTRAINT fk_workstation_roles_role_id FOREIGN KEY (role_id) REFERENCES roles (id)
);
CREATE INDEX ix_workstation_roles_role_id ON workstation_roles (role_id);

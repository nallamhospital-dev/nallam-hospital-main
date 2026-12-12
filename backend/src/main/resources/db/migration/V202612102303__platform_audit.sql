-- Append-only, hash-chained audit trail (01-platform §4.11, K14 §4, D-022).
-- No updated_* or version columns: a row is never changed. In staging/production the app's
-- database user has only SELECT and INSERT on audit_logs (deploy/mysql/app-user-grants.sql).

CREATE TABLE audit_logs (
  id             BIGINT       NOT NULL AUTO_INCREMENT,
  at             DATETIME(3)  NOT NULL,
  user_id        BIGINT       NULL,
  action         VARCHAR(40)  NOT NULL,
  entity         VARCHAR(40)  NOT NULL,
  entity_id      VARCHAR(40)  NULL,
  details        JSON         NULL,
  ip             VARCHAR(45)  NULL,
  workstation_id BIGINT       NULL,
  trace_id       VARCHAR(64)  NULL,
  prev_hash      CHAR(64)     NOT NULL,
  hash           CHAR(64)     NOT NULL,
  CONSTRAINT pk_audit_logs PRIMARY KEY (id),
  CONSTRAINT uk_audit_logs_hash UNIQUE (hash),
  CONSTRAINT fk_audit_logs_user_id FOREIGN KEY (user_id) REFERENCES users (id),
  CONSTRAINT fk_audit_logs_workstation_id FOREIGN KEY (workstation_id) REFERENCES workstations (id)
);
CREATE INDEX ix_audit_logs_at ON audit_logs (at);
CREATE INDEX ix_audit_logs_user_id_at ON audit_logs (user_id, at);
CREATE INDEX ix_audit_logs_entity ON audit_logs (entity, entity_id);

-- One row, locked by every writer, so chain links are made one at a time and in id order.
CREATE TABLE audit_chain_head (
  id        TINYINT  NOT NULL,
  last_hash CHAR(64) NOT NULL,
  last_id   BIGINT   NOT NULL,
  CONSTRAINT pk_audit_chain_head PRIMARY KEY (id),
  CONSTRAINT ck_audit_chain_head_single CHECK (id = 1)
);
INSERT INTO audit_chain_head (id, last_hash, last_id)
VALUES (1, '0000000000000000000000000000000000000000000000000000000000000000', 0);

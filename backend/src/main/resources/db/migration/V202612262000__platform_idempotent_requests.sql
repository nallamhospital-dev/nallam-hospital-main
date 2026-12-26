-- The first answer to a request that moves money or stock, kept for a day so that a repeated
-- Idempotency-Key (double click, lost connection) returns it instead of saving twice (docs/ai/08).
CREATE TABLE idempotent_requests (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  user_id     BIGINT       NOT NULL,
  endpoint    VARCHAR(200) NOT NULL,
  request_key VARCHAR(64)  NOT NULL,
  response    LONGTEXT     NULL,
  created_at  DATETIME(3)  NOT NULL,
  CONSTRAINT pk_idempotent_requests PRIMARY KEY (id),
  CONSTRAINT uk_idempotent_requests_key UNIQUE (user_id, request_key, endpoint),
  CONSTRAINT fk_idempotent_requests_user FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE INDEX ix_idempotent_requests_created_at ON idempotent_requests (created_at);

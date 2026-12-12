-- Visible document numbers (K17, 01-platform §4.7). One row per key and period: the year for yearly
-- numbers, the day (and doctor) for daily tokens, '-' for numbers that never reset. The row is
-- locked inside the business transaction, so two counters never get the same number and a
-- rolled-back sale leaves no gap (Q-8).
CREATE TABLE number_sequences (
  seq_key    VARCHAR(40)  NOT NULL,
  period     VARCHAR(40)  NOT NULL,
  current_value BIGINT       NOT NULL DEFAULT 0,
  updated_at DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  CONSTRAINT pk_number_sequences PRIMARY KEY (seq_key, period),
  CONSTRAINT ck_number_sequences_value CHECK (current_value >= 0)
);

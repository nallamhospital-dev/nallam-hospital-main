-- Phase 7 Lab Part 2, slice L2a (docs/modules/07-lab-part2.md §7): token call and tube collection.
-- Additive only: Part 1 rows get WAITING tokens and uncollected tubes.

ALTER TABLE lab_visits
  ADD COLUMN token_status VARCHAR(8)  NOT NULL DEFAULT 'WAITING',
  ADD COLUMN called_at    DATETIME(3) NULL,
  ADD COLUMN called_by    BIGINT      NULL,
  ADD CONSTRAINT ck_lab_visits_token_status CHECK (token_status IN ('WAITING', 'CALLED', 'DONE'));

ALTER TABLE lab_samples
  ADD COLUMN collected_at DATETIME(3) NULL,
  ADD COLUMN collected_by BIGINT      NULL,
  ADD COLUMN received_at  DATETIME(3) NULL,
  ADD COLUMN received_by  BIGINT      NULL,
  ADD COLUMN version      INT         NOT NULL DEFAULT 0,
  ADD CONSTRAINT ck_lab_samples_received CHECK (received_at IS NULL OR collected_at IS NOT NULL);

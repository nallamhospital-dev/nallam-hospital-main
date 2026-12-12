-- Settings the Super Admin changes at run time (ER diagram: SETTINGS; the Settings task adds more
-- keys). First key: whether two-step sign-in is asked for Owner and Admin (D-026). It starts on.

CREATE TABLE settings (
  setting_key VARCHAR(100) NOT NULL,
  module      VARCHAR(30)  NOT NULL,
  value       JSON         NOT NULL,
  updated_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by  BIGINT       NULL,
  version     INT          NOT NULL DEFAULT 0,
  CONSTRAINT pk_settings PRIMARY KEY (setting_key),
  CONSTRAINT fk_settings_updated_by FOREIGN KEY (updated_by) REFERENCES users (id)
);

INSERT INTO settings (setting_key, module, value) VALUES
  ('security.twoStepRequired', 'platform', CAST('true' AS JSON));

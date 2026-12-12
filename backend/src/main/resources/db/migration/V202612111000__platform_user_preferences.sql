-- Screen preferences kept per user, not per browser: counter PCs are shared, and the app may not
-- keep anything in browser storage (docs/ai/07). Light/dark theme and the collapsed sidebar (D-029).
ALTER TABLE users
  ADD COLUMN ui_theme             VARCHAR(5) NOT NULL DEFAULT 'LIGHT',
  ADD COLUMN ui_sidebar_collapsed BOOLEAN    NOT NULL DEFAULT FALSE,
  ADD CONSTRAINT ck_users_ui_theme CHECK (ui_theme IN ('LIGHT', 'DARK'));

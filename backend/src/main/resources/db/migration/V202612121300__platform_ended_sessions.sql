-- Why a session was ended for its user (signed in elsewhere, ended by an administrator), so the
-- browser that comes back with the old cookie is told the reason instead of "inactivity".
-- Only a SHA-256 of the session id is kept: a row cannot be turned back into a usable session.
-- Rows older than a day are removed whenever a new one is written.
CREATE TABLE ended_sessions (
  session_hash CHAR(64)    NOT NULL,
  reason       VARCHAR(30) NOT NULL,
  ended_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  CONSTRAINT pk_ended_sessions PRIMARY KEY (session_hash),
  CONSTRAINT ck_ended_sessions_reason CHECK (
    reason IN ('SIGNED_IN_ELSEWHERE', 'ACCOUNT_CHANGED_ELSEWHERE', 'SESSION_ENDED_BY_ADMIN'))
);
CREATE INDEX ix_ended_sessions_ended_at ON ended_sessions (ended_at);

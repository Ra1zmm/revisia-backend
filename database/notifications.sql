-- RévisIA: notifications table (the only added table; existing tables are not modified).
-- Run: psql -U postgres -d revisia -f database/notifications.sql
-- BIGINT works whether users.id is INTEGER (SERIAL) or BIGINT (BIGSERIAL).

CREATE TABLE IF NOT EXISTS notifications (
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    quiz_id     BIGINT               REFERENCES quizzes (id) ON DELETE SET NULL,
    message     TEXT        NOT NULL,
    is_read     BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_notifications_user ON notifications (user_id, created_at DESC);

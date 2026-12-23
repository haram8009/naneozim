CREATE TABLE ai_preference (
    user_id BIGINT NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    channel TEXT NOT NULL CHECK (channel IN ('TEXT', 'PHOTO')),
    enabled BOOLEAN NOT NULL,
    notice_version INTEGER NOT NULL CHECK (notice_version > 0),
    changed_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY (user_id, channel)
);

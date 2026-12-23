CREATE TABLE ai_month (
    month_start DATE PRIMARY KEY,
    won NUMERIC NOT NULL CHECK (won >= 0)
);
CREATE TABLE ai_daily (
    user_id BIGINT REFERENCES app_user(id) ON DELETE CASCADE,
    day_kst DATE NOT NULL,
    channel TEXT NOT NULL CHECK (channel IN ('TEXT', 'PHOTO')),
    calls INTEGER NOT NULL CHECK (calls > 0),
    PRIMARY KEY (user_id, day_kst, channel)
);

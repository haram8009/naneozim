-- 기존 방과 구버전 앱으로 만든 방은 목적지로 제목을 표시한다.
ALTER TABLE trip ADD COLUMN trip_name varchar(30)
    CHECK (trip_name IS NULL OR length(btrim(trip_name)) > 0);

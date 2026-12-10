-- 카카오로 로그인한 사용자(data-model app_user). user는 예약어라 app_user
CREATE SEQUENCE app_user_seq START WITH 1 INCREMENT BY 50;

CREATE TABLE app_user (
    id            BIGINT      NOT NULL DEFAULT nextval('app_user_seq'),
    kakao_user_id BIGINT      NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL,
    CONSTRAINT app_user_pk PRIMARY KEY (id),
    CONSTRAINT app_user_kakao_user_id_uk UNIQUE (kakao_user_id)
);

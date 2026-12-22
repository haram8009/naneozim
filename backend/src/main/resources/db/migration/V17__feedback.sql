-- 베타 사용자가 앱에서 보낸 의견(베타 W4, #341). 행은 SQL로만 만든다.
-- 시트로 보내는 것은 #350이 sync_status를 보고 한다. 보낸 뒤의 상태 값은 #350이 더한다.
CREATE SEQUENCE feedback_seq;

CREATE TABLE feedback (
    id              BIGINT        NOT NULL DEFAULT nextval('feedback_seq'),
    user_id         BIGINT        NOT NULL,
    category        VARCHAR(16)   NOT NULL,
    text            VARCHAR(1000) NOT NULL,
    screen          VARCHAR(100)  NOT NULL,
    version         VARCHAR(40)   NOT NULL,
    idempotency_key UUID          NOT NULL,
    sync_status     VARCHAR(16)   NOT NULL DEFAULT 'PENDING',
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT feedback_pk PRIMARY KEY (id),
    -- 계정이 지워지면 그 사람의 의견도 함께 지운다. 보관 정리의 계정 삭제가 막히지 않는다
    CONSTRAINT feedback_user_fk FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    -- 같은 사람이 같은 키로 다시 보내면 처음 의견을 돌려준다. 키는 사용자마다 따로다
    CONSTRAINT feedback_user_key_uk UNIQUE (user_id, idempotency_key),
    CONSTRAINT feedback_category_ck
        CHECK (category IN ('BUG', 'INCONVENIENCE', 'SUGGESTION', 'PRAISE')),
    CONSTRAINT feedback_text_ck CHECK (text <> '' AND text = btrim(text)),
    CONSTRAINT feedback_screen_ck CHECK (screen <> ''),
    CONSTRAINT feedback_version_ck CHECK (version <> ''),
    CONSTRAINT feedback_sync_status_ck CHECK (sync_status IN ('PENDING'))
);

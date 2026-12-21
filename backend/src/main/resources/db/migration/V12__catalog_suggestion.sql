-- 이름 매칭(AI·N) 결과 저장. 같은 이름을 다시 찾으면 모델을 부르지 않고 이 행을 쓴다(log 12/21 이름 매칭 API).
-- name_key는 숫자열·이메일을 지우고 정규화한 이름(CatalogNames.normalize). catalog_version은 보낸 품목 목록(번호·표준명)의 지문이라
-- 품목을 더하거나 빼거나 이름을 바꾸면, prompt_version은 지시문이 바뀌면 달라져 예전 행은 더 읽지 않는다. 성공한 결과(후보 있음·없음)만 넣는다.
CREATE TABLE catalog_suggestion (
    name_key         VARCHAR(40) NOT NULL,
    catalog_version  INTEGER     NOT NULL,
    prompt_version   INTEGER     NOT NULL,
    -- 고른 차례대로 0~3개. 빈 배열이면 비슷한 품목이 없다
    catalog_item_ids BIGINT[]    NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL,
    CONSTRAINT catalog_suggestion_pk PRIMARY KEY (name_key, catalog_version, prompt_version),
    CONSTRAINT catalog_suggestion_key_ck CHECK (name_key <> ''),
    CONSTRAINT catalog_suggestion_ids_ck CHECK (cardinality(catalog_item_ids) <= 3)
);

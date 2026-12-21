-- 여행지 맞춤 초기 짐(AI 짐 추천 설계 7장, 작업표 T04). 표만 만든다. tag_item 데이터와 새 품목은 검토(T02) 뒤
-- 따로 넣는다(log 12/21)

-- 태그 19개(설계 7장 태그). 태그 목록이나 기준을 바꾸면 태그 버전을 올리고 이 목록도 새 마이그레이션으로 고친다
CREATE FUNCTION packing_tags() RETURNS VARCHAR(20)[]
    LANGUAGE sql IMMUTABLE
    RETURN ARRAY[
        'HOT', 'COLD', 'RAINY', 'TEMP_GAP', 'STRONG_SUN', 'DRY',
        'MOSQUITO', 'DUST', 'TAP_WATER', 'LONG_FLIGHT', 'DRESS_CODE',
        'WATER', 'HIKING', 'WALKING', 'SHOPPING', 'THEME_PARK', 'SNOW_SPORT', 'CAMPING', 'DRIVE'
    ]::VARCHAR(20)[];

-- 태그 → 품목. 수량은 packing_template과 같이 base_quantity + per_night_quantity × 박 수이고, 0이면 만들지 않는다.
-- 검토한 행만 넣는다
CREATE TABLE tag_item (
    tag                VARCHAR(20) NOT NULL,
    -- NULL이면 국내·국제 모두
    route              VARCHAR(20),
    catalog_item_id    BIGINT      NOT NULL,
    category           VARCHAR(20) NOT NULL,
    base_quantity      INTEGER     NOT NULL,
    per_night_quantity INTEGER     NOT NULL,
    -- 여러 태그가 같은 품목을 가리키면 앞선 태그의 이유를 쓴다
    sort_order         INTEGER     NOT NULL,
    reviewed_at        DATE        NOT NULL,
    CONSTRAINT tag_item_pk PRIMARY KEY (tag, catalog_item_id),
    CONSTRAINT tag_item_catalog_item_fk FOREIGN KEY (catalog_item_id) REFERENCES catalog_item (id),
    CONSTRAINT tag_item_tag_ck CHECK (tag = ANY (packing_tags())),
    CONSTRAINT tag_item_route_ck CHECK (route IN ('DOMESTIC', 'INTERNATIONAL')),
    CONSTRAINT tag_item_category_ck CHECK (category IN ('SHARED', 'REQUIRED', 'PERSONAL')),
    CONSTRAINT tag_item_quantity_ck CHECK (base_quantity >= 0 AND per_night_quantity >= 0
                                           AND base_quantity + per_night_quantity > 0)
);
CREATE INDEX tag_item_catalog_item_idx ON tag_item (catalog_item_id);

-- 여행지 태그 캐시. 목적지 키는 입력을 정규화한 문자열(NFC, 공백 없음, 영문 소문자. CatalogNames.normalize)이고,
-- 미리 만드는 여행지는 별칭마다 한 행이다. 노선으로 같은 이름(광주·광저우)을 가른다
CREATE TABLE destination_profile (
    destination_key VARCHAR(20)    NOT NULL,
    route           VARCHAR(20)    NOT NULL,
    start_month     SMALLINT       NOT NULL,
    tag_version     INTEGER        NOT NULL,
    -- false면 장소가 아니거나 모르는 곳이라 태그가 없다
    known           BOOLEAN        NOT NULL,
    tags            VARCHAR(20)[]  NOT NULL,
    -- SEEDED: 미리 만들고 사람이 검토, GENERATED: 실시간으로 만든 것
    source          VARCHAR(20)    NOT NULL,
    -- 사람이 검토한 날. NULL이면 아직 검토하지 않았다
    reviewed_at     DATE,
    created_at      TIMESTAMPTZ    NOT NULL,
    CONSTRAINT destination_profile_pk PRIMARY KEY (destination_key, route, start_month, tag_version),
    CONSTRAINT destination_profile_key_ck CHECK (destination_key <> ''),
    CONSTRAINT destination_profile_route_ck CHECK (route IN ('DOMESTIC', 'INTERNATIONAL')),
    CONSTRAINT destination_profile_month_ck CHECK (start_month BETWEEN 1 AND 12),
    CONSTRAINT destination_profile_tag_version_ck CHECK (tag_version >= 1),
    CONSTRAINT destination_profile_tags_ck CHECK (tags <@ packing_tags() AND array_position(tags, NULL) IS NULL),
    CONSTRAINT destination_profile_known_ck CHECK (known OR cardinality(tags) = 0),
    CONSTRAINT destination_profile_source_ck CHECK (source IN ('SEEDED', 'GENERATED'))
);

-- 방을 만들 때 쓴 추천. 멤버가 참여하면 이 태그로 개인 추천을 만든다(AI를 다시 부르지 않는다).
-- READY: 태그로 추천함, NONE: 여행지 미인식·태그 0개, SKIPPED: 실패 후 기본 짐으로 진행, OFF: 추천 기능 꺼짐
CREATE TABLE trip_recommendation (
    trip_id BIGINT        NOT NULL,
    status  VARCHAR(20)   NOT NULL,
    tags    VARCHAR(20)[] NOT NULL,
    CONSTRAINT trip_recommendation_pk PRIMARY KEY (trip_id),
    CONSTRAINT trip_recommendation_trip_fk FOREIGN KEY (trip_id) REFERENCES trip (id),
    CONSTRAINT trip_recommendation_status_ck CHECK (status IN ('READY', 'NONE', 'SKIPPED', 'OFF')),
    CONSTRAINT trip_recommendation_tags_ck CHECK (tags <@ packing_tags() AND array_position(tags, NULL) IS NULL),
    CONSTRAINT trip_recommendation_status_tags_ck CHECK ((status = 'READY') = (cardinality(tags) > 0))
);

-- 처음 개인 짐을 고른 시각. NULL이면 아직 고르지 않아 내 짐에 처음 들어올 때 고르는 화면을 다시 보인다.
-- 이 기능 전에 참여한 멤버는 개인 짐이 이미 있으므로 참여 시각으로 채운다(api.md 기존 데이터)
ALTER TABLE member ADD COLUMN initial_items_chosen_at TIMESTAMPTZ;
UPDATE member SET initial_items_chosen_at = joined_at;

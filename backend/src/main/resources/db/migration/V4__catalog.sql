-- 기준 데이터: 품목, 별칭, 기본 목록 틀(data-model 기준 데이터). 처음 데이터만 Flyway로 넣고, 이후에는 SQL로 직접 고친다
-- 반입 규칙(carriage_rule)은 반입 검사(#30)에서 더한다
CREATE SEQUENCE catalog_item_seq START WITH 1 INCREMENT BY 50;
CREATE SEQUENCE packing_template_seq START WITH 1 INCREMENT BY 50;

CREATE TABLE catalog_item (
    id               BIGINT      NOT NULL DEFAULT nextval('catalog_item_seq'),
    name             VARCHAR(20) NOT NULL,
    -- 1개당 예상 무게(g)
    default_weight_g INTEGER     NOT NULL,
    CONSTRAINT catalog_item_pk PRIMARY KEY (id),
    CONSTRAINT catalog_item_name_uk UNIQUE (name),
    CONSTRAINT catalog_item_weight_ck CHECK (default_weight_g >= 0)
);

-- 짐 이름을 품목과 맞출 때 쓴다. alias는 정규화한 이름(NFC, 공백 없음, 영문 소문자. CatalogNames.normalize)
CREATE TABLE catalog_alias (
    alias           VARCHAR(40) NOT NULL,
    catalog_item_id BIGINT      NOT NULL,
    CONSTRAINT catalog_alias_pk PRIMARY KEY (alias),
    CONSTRAINT catalog_alias_item_fk FOREIGN KEY (catalog_item_id) REFERENCES catalog_item (id)
);
CREATE INDEX catalog_alias_item_idx ON catalog_alias (catalog_item_id);

-- 기본 목록 틀. 수량은 base_quantity + per_night_quantity × 박 수이고, 0이면 만들지 않는다(당일치기)
CREATE TABLE packing_template (
    id                 BIGINT      NOT NULL DEFAULT nextval('packing_template_seq'),
    -- NULL이면 국내·국제 모두
    route              VARCHAR(20),
    -- NULL이면 모든 숙소. 12/18에는 쓰지 않는다
    lodging_type       VARCHAR(20),
    category           VARCHAR(20) NOT NULL,
    catalog_item_id    BIGINT      NOT NULL,
    base_quantity      INTEGER     NOT NULL,
    per_night_quantity INTEGER     NOT NULL,
    sort_order         INTEGER     NOT NULL,
    CONSTRAINT packing_template_pk PRIMARY KEY (id),
    CONSTRAINT packing_template_item_fk FOREIGN KEY (catalog_item_id) REFERENCES catalog_item (id),
    CONSTRAINT packing_template_route_ck CHECK (route IN ('DOMESTIC', 'INTERNATIONAL')),
    CONSTRAINT packing_template_category_ck CHECK (category IN ('SHARED', 'REQUIRED', 'PERSONAL')),
    CONSTRAINT packing_template_quantity_ck CHECK (base_quantity >= 0 AND per_night_quantity >= 0
                                                   AND base_quantity + per_night_quantity > 0)
);

-- 품목과 1개당 예상 무게. 일반적인 값을 어림한 것이다(log 12/10 기준 데이터 품목)
INSERT INTO catalog_item (name, default_weight_g) VALUES
    -- 옷
    ('상의', 200), ('하의', 400), ('속옷', 50), ('양말', 40), ('잠옷', 300),
    ('겉옷', 600), ('패딩', 800), ('후드티', 500), ('반바지', 200), ('청바지', 600),
    ('원피스', 300), ('수영복', 150), ('래시가드', 250), ('모자', 100), ('운동화', 700),
    ('슬리퍼', 300), ('샌들', 400), ('목도리', 200), ('장갑', 80), ('선글라스', 50),
    ('벨트', 150),
    -- 씻기·꾸미기
    ('세면도구', 300), ('칫솔', 20), ('치약', 100), ('샴푸', 300), ('린스', 300),
    ('바디워시', 300), ('클렌징폼', 150), ('스킨케어', 200), ('선크림', 100), ('화장품 파우치', 400),
    ('면도기', 100), ('빗', 50), ('헤어드라이어', 500), ('고데기', 300), ('수건', 200),
    ('콘택트렌즈', 50), ('렌즈 세척액', 150), ('안경', 30), ('립밤', 10), ('데오드란트', 60),
    ('핸드크림', 50), ('마스크팩', 30), ('손톱깎이', 30), ('생리용품', 100),
    -- 전자기기
    ('휴대폰 충전기', 100), ('보조배터리', 200), ('멀티 어댑터', 100), ('멀티탭', 300), ('이어폰', 50),
    ('헤드폰', 250), ('카메라', 500), ('노트북', 1500), ('노트북 충전기', 300), ('태블릿', 500),
    ('셀카봉', 150), ('전자책', 200), ('유심', 5), ('포켓 와이파이', 200), ('휴대용 선풍기', 200),
    -- 서류·지갑
    ('여권', 50), ('신분증', 20), ('지갑', 150), ('국제운전면허증', 30),
    -- 약·위생
    ('상비약', 200), ('밴드', 20), ('물티슈', 200), ('휴지', 100), ('마스크', 10),
    ('손소독제', 60), ('모기 기피제', 100),
    -- 여행 용품
    ('지퍼백', 50), ('우산', 300), ('우비', 150), ('목베개', 200), ('안대', 20),
    ('귀마개', 10), ('텀블러', 300), ('장바구니', 50), ('보조 가방', 300), ('자물쇠', 100),
    ('세탁 세제', 200), ('옷걸이', 50), ('손전등', 150), ('담요', 400),
    -- 먹을 것·놀 것
    ('생수', 500), ('컵라면', 120), ('과자', 100), ('휴대용 버너', 1500), ('부탄가스', 350),
    ('돗자리', 500), ('책', 300), ('필기구', 30), ('수첩', 100), ('보드게임', 500);

-- 품목 이름 자신을 별칭으로 넣는다(정규화: 공백을 지우고 소문자. 이 파일의 이름은 NFC다)
INSERT INTO catalog_alias (alias, catalog_item_id)
SELECT regexp_replace(lower(name), '\s', '', 'g'), id FROM catalog_item;

-- 다른 이름. 정규화한 모양으로 쓴다
INSERT INTO catalog_alias (alias, catalog_item_id)
SELECT a.alias, c.id
FROM (VALUES
    ('티셔츠', '상의'), ('셔츠', '상의'), ('t셔츠', '상의'), ('바지', '하의'), ('팬티', '속옷'),
    ('브라', '속옷'), ('잠옷바지', '잠옷'), ('외투', '겉옷'), ('재킷', '겉옷'), ('자켓', '겉옷'),
    ('점퍼', '겉옷'), ('바람막이', '겉옷'), ('가디건', '겉옷'), ('패딩점퍼', '패딩'), ('롱패딩', '패딩'),
    ('후드', '후드티'), ('후드집업', '후드티'), ('맨투맨', '후드티'), ('반팔', '상의'),
    ('비키니', '수영복'), ('수영모', '수영복'), ('캡모자', '모자'), ('신발', '운동화'), ('스니커즈', '운동화'),
    ('쪼리', '슬리퍼'), ('목폴라', '목도리'), ('머플러', '목도리'), ('선그라스', '선글라스'),
    ('세면용품', '세면도구'), ('세안도구', '세면도구'), ('칫솔치약', '세면도구'), ('바디샤워', '바디워시'),
    ('컨디셔너', '린스'), ('트리트먼트', '린스'), ('폼클렌징', '클렌징폼'), ('클렌저', '클렌징폼'),
    ('기초화장품', '스킨케어'), ('화장품', '스킨케어'), ('로션', '스킨케어'), ('스킨로션', '스킨케어'),
    ('썬크림', '선크림'), ('자외선차단제', '선크림'), ('선블록', '선크림'), ('썬블록', '선크림'),
    ('선스틱', '선크림'), ('메이크업파우치', '화장품 파우치'),
    ('파우치', '화장품 파우치'), ('쉐이버', '면도기'), ('드라이기', '헤어드라이어'),
    ('드라이어', '헤어드라이어'), ('헤어드라이기', '헤어드라이어'), ('매직기', '고데기'), ('타월', '수건'),
    ('타올', '수건'), ('렌즈', '콘택트렌즈'), ('렌즈액', '렌즈 세척액'),
    ('식염수', '렌즈 세척액'), ('렌즈세정액', '렌즈 세척액'), ('안경케이스', '안경'), ('데오도란트', '데오드란트'),
    ('생리대', '생리용품'), ('탐폰', '생리용품'),
    ('충전기', '휴대폰 충전기'), ('폰충전기', '휴대폰 충전기'), ('핸드폰충전기', '휴대폰 충전기'),
    ('충전케이블', '휴대폰 충전기'), ('케이블', '휴대폰 충전기'), ('c타입케이블', '휴대폰 충전기'),
    ('배터리팩', '보조배터리'), ('powerbank', '보조배터리'),
    ('어댑터', '멀티 어댑터'), ('어댑터플러그', '멀티 어댑터'), ('돼지코', '멀티 어댑터'),
    ('변환플러그', '멀티 어댑터'), ('여행용어댑터', '멀티 어댑터'), ('adapter', '멀티 어댑터'),
    ('멀티콘센트', '멀티탭'), ('에어팟', '이어폰'), ('버즈', '이어폰'), ('블루투스이어폰', '이어폰'),
    ('헤드셋', '헤드폰'), ('디카', '카메라'), ('필름카메라', '카메라'), ('액션캠', '카메라'),
    ('고프로', '카메라'), ('랩탑', '노트북'), ('맥북', '노트북'), ('아이패드', '태블릿'),
    ('갤럭시탭', '태블릿'), ('이북리더', '전자책'), ('킨들', '전자책'), ('usim', '유심'),
    ('심카드', '유심'), ('와이파이도시락', '포켓 와이파이'),
    ('손풍기', '휴대용 선풍기'), ('미니선풍기', '휴대용 선풍기'), ('passport', '여권'),
    ('주민등록증', '신분증'), ('운전면허증', '신분증'), ('면허증', '신분증'), ('국제면허증', '국제운전면허증'),
    ('구급약', '상비약'), ('비상약', '상비약'), ('약', '상비약'), ('소화제', '상비약'),
    ('진통제', '상비약'), ('해열제', '상비약'), ('감기약', '상비약'), ('멀미약', '상비약'),
    ('반창고', '밴드'), ('대일밴드', '밴드'), ('티슈', '휴지'), ('휴대용티슈', '휴지'),
    ('두루마리휴지', '휴지'), ('kf94', '마스크'), ('손세정제', '손소독제'), ('모기퇴치제', '모기 기피제'),
    ('모기스프레이', '모기 기피제'), ('비닐백', '지퍼백'), ('위생봉투', '지퍼백'), ('양산', '우산'),
    ('우의', '우비'), ('비옷', '우비'), ('여행용베개', '목베개'), ('수면안대', '안대'),
    ('이어플러그', '귀마개'), ('물병', '텀블러'), ('보온병', '텀블러'), ('에코백', '장바구니'),
    ('백팩', '보조 가방'), ('크로스백', '보조 가방'), ('캐리어자물쇠', '자물쇠'),
    ('세제', '세탁 세제'), ('빨래세제', '세탁 세제'), ('랜턴', '손전등'), ('무릎담요', '담요'),
    ('물', '생수'), ('라면', '컵라면'), ('간식', '과자'), ('버너', '휴대용 버너'),
    ('가스', '부탄가스'), ('부탄', '부탄가스'), ('피크닉매트', '돗자리'), ('펜', '필기구'),
    ('볼펜', '필기구'), ('노트', '수첩'), ('다이어리', '수첩'), ('카드게임', '보드게임')
) AS a (alias, item_name)
JOIN catalog_item c ON c.name = a.item_name;

-- 기본 목록(log 12/10 기본 목록 품목): 국제 19개, 국내 18개. 당일치기는 상의·속옷·양말이 빠져 16개, 15개
INSERT INTO packing_template (route, category, catalog_item_id, base_quantity, per_night_quantity, sort_order)
SELECT t.route, t.category, c.id, t.base_quantity, t.per_night_quantity, t.sort_order
FROM (VALUES
    (NULL,            'SHARED',   '상비약',        1, 0, 10),
    (NULL,            'SHARED',   '멀티탭',        1, 0, 20),
    (NULL,            'SHARED',   '물티슈',        1, 0, 30),
    (NULL,            'SHARED',   '지퍼백',        1, 0, 40),
    ('INTERNATIONAL', 'SHARED',   '멀티 어댑터',   1, 0, 50),
    ('INTERNATIONAL', 'REQUIRED', '여권',          1, 0, 110),
    ('DOMESTIC',      'REQUIRED', '신분증',        1, 0, 120),
    (NULL,            'REQUIRED', '휴대폰 충전기', 1, 0, 130),
    (NULL,            'REQUIRED', '지갑',          1, 0, 140),
    (NULL,            'PERSONAL', '상의',          0, 1, 210),
    (NULL,            'PERSONAL', '하의',          1, 0, 220),
    (NULL,            'PERSONAL', '속옷',          0, 1, 230),
    (NULL,            'PERSONAL', '양말',          0, 1, 240),
    (NULL,            'PERSONAL', '잠옷',          1, 0, 250),
    (NULL,            'PERSONAL', '세면도구',      1, 0, 260),
    (NULL,            'PERSONAL', '스킨케어',      1, 0, 270),
    (NULL,            'PERSONAL', '선크림',        1, 0, 280),
    (NULL,            'PERSONAL', '보조배터리',    1, 0, 290),
    (NULL,            'PERSONAL', '우산',          1, 0, 300),
    (NULL,            'PERSONAL', '이어폰',        1, 0, 310)
) AS t (route, category, item_name, base_quantity, per_night_quantity, sort_order)
JOIN catalog_item c ON c.name = t.item_name;

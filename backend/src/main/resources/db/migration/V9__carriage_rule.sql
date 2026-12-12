-- 반입 규칙(data-model 기준 데이터 carriage_rule, SP3). 처음 데이터만 Flyway로 넣고, 이후에는 SQL로 직접 고친다.
-- 12/18에는 10개 품목만 넣는다(sprint-plan 2장, log 12/12 반입 규칙 12/18 품목). 규칙이 있는 품목이 위험 품목이다
CREATE SEQUENCE carriage_rule_seq START WITH 1 INCREMENT BY 50;

CREATE TABLE carriage_rule (
    id               BIGINT       NOT NULL DEFAULT nextval('carriage_rule_seq'),
    catalog_item_id  BIGINT       NOT NULL,
    -- NULL이면 국내·국제 모두
    route            VARCHAR(20),
    location         VARCHAR(20)  NOT NULL,
    verdict          VARCHAR(20)  NOT NULL,
    -- 한 멤버가 가질 수 있는 같은 품목(별칭 포함)의 수량. 넘으면 FORBIDDEN(log 12/12 개수 제한을 넘는 짐)
    max_quantity     INTEGER,
    -- 용량에 따라 판정이 달라진다. 12/18에는 '확인 필요'로 판정한다(log 액체 용량 판정)
    volume_dependent BOOLEAN      NOT NULL DEFAULT false,
    note             VARCHAR(100),
    source_url       VARCHAR(500) NOT NULL,
    effective_date   DATE         NOT NULL,
    CONSTRAINT carriage_rule_pk PRIMARY KEY (id),
    CONSTRAINT carriage_rule_item_fk FOREIGN KEY (catalog_item_id) REFERENCES catalog_item (id),
    CONSTRAINT carriage_rule_route_ck CHECK (route IN ('DOMESTIC', 'INTERNATIONAL')),
    CONSTRAINT carriage_rule_location_ck CHECK (location IN ('CABIN', 'CHECKED', 'ON_BODY')),
    CONSTRAINT carriage_rule_verdict_ck CHECK (verdict IN ('ALLOWED', 'LIMITED', 'FORBIDDEN')),
    CONSTRAINT carriage_rule_quantity_ck CHECK (max_quantity >= 1)
);
-- 품목·노선·위치마다 규칙 하나
CREATE UNIQUE INDEX carriage_rule_uk ON carriage_rule (catalog_item_id, coalesce(route, ''), location);

-- 규칙이 있는데 품목에 없던 것
INSERT INTO catalog_item (name, default_weight_g) VALUES
    ('라이터', 20), ('전자담배', 100), ('공구', 200), ('가위', 50), ('칼', 100);

INSERT INTO catalog_alias (alias, catalog_item_id)
SELECT a.alias, c.id
FROM (VALUES
    ('라이터', '라이터'), ('lighter', '라이터'),
    ('전자담배', '전자담배'), ('아이코스', '전자담배'), ('궐련형전자담배', '전자담배'), ('액상전자담배', '전자담배'),
    ('공구', '공구'), ('공구세트', '공구'), ('드라이버', '공구'), ('렌치', '공구'), ('스패너', '공구'), ('펜치', '공구'),
    ('가위', '가위'), ('미용가위', '가위'),
    ('칼', '칼'), ('과도', '칼'), ('커터칼', '칼'), ('맥가이버칼', '칼'), ('주머니칼', '칼'), ('캠핑칼', '칼'),
    ('보조배터리팩', '보조배터리'), ('휴대용배터리', '보조배터리'), ('powerbank', '보조배터리'),
    ('부탄가스캔', '부탄가스')
) AS a(alias, item)
JOIN catalog_item c ON c.name = a.item
ON CONFLICT (alias) DO NOTHING;

-- 위치마다 판정. 2026-12-12에 공식 안내로 확인했다
INSERT INTO carriage_rule (catalog_item_id, location, verdict, max_quantity, volume_dependent, note,
                           source_url, effective_date)
SELECT c.id, r.location, r.verdict, r.max_quantity, r.volume_dependent, r.note, r.source_url,
       r.effective_date::date
FROM (VALUES
    ('보조배터리', 'CABIN',   'LIMITED',   2,    false, '1인 2개, 160Wh 이하. 기내에서 충전·사용 금지',
     'https://www.jejuair.net/ko/customerServiceCenter/noticeDetail.do?billboardNo=0000000704', '2026-12-12'),
    ('보조배터리', 'ON_BODY', 'LIMITED',   2,    false, '1인 2개, 160Wh 이하. 기내에서 충전·사용 금지',
     'https://www.jejuair.net/ko/customerServiceCenter/noticeDetail.do?billboardNo=0000000704', '2026-12-12'),
    ('보조배터리', 'CHECKED', 'FORBIDDEN', NULL, false, '위탁 수하물에 넣을 수 없어요',
     'https://www.jejuair.net/ko/customerServiceCenter/noticeDetail.do?billboardNo=0000000704', '2026-12-12'),
    ('전자담배',   'CABIN',   'LIMITED',   NULL, false, '기내에서 충전·사용 금지',
     'https://www.koreanair.com/ot/ko/airport/baggage/restricted-items/checked', '2026-12-12'),
    ('전자담배',   'ON_BODY', 'LIMITED',   NULL, false, '기내에서 충전·사용 금지',
     'https://www.koreanair.com/ot/ko/airport/baggage/restricted-items/checked', '2026-12-12'),
    ('전자담배',   'CHECKED', 'FORBIDDEN', NULL, false, '위탁 수하물에 넣을 수 없어요',
     'https://www.koreanair.com/ot/ko/airport/baggage/restricted-items/checked', '2026-12-12'),
    ('라이터',     'CABIN',   'LIMITED',   1,    false, '1인 1개. 토치·플라즈마 라이터는 금지',
     'https://www.koreanair.com/ot/ko/airport/baggage/restricted-items/checked', '2026-12-12'),
    ('라이터',     'ON_BODY', 'LIMITED',   1,    false, '1인 1개. 토치·플라즈마 라이터는 금지',
     'https://www.koreanair.com/ot/ko/airport/baggage/restricted-items/checked', '2026-12-12'),
    ('라이터',     'CHECKED', 'FORBIDDEN', NULL, false, '위탁 수하물에 넣을 수 없어요',
     'https://www.koreanair.com/ot/ko/airport/baggage/restricted-items/checked', '2026-12-12'),
    ('부탄가스',   'CABIN',   'FORBIDDEN', NULL, false, '인화성 가스라 실을 수 없어요',
     'https://www.airpremia.com/kr/ko/support/baggage/prohibition', '2026-12-12'),
    ('부탄가스',   'ON_BODY', 'FORBIDDEN', NULL, false, '인화성 가스라 실을 수 없어요',
     'https://www.airpremia.com/kr/ko/support/baggage/prohibition', '2026-12-12'),
    ('부탄가스',   'CHECKED', 'FORBIDDEN', NULL, false, '인화성 가스라 실을 수 없어요',
     'https://www.airpremia.com/kr/ko/support/baggage/prohibition', '2026-12-12'),
    ('샴푸',       'CABIN',   'LIMITED',   NULL, true,  '용기마다 100ml 이하, 1L 지퍼백 1개',
     'https://www.airport.kr/ap_ko/1014/subview.do', '2026-12-12'),
    ('샴푸',       'ON_BODY', 'LIMITED',   NULL, true,  '용기마다 100ml 이하, 1L 지퍼백 1개',
     'https://www.airport.kr/ap_ko/1014/subview.do', '2026-12-12'),
    ('샴푸',       'CHECKED', 'ALLOWED',   NULL, false, NULL,
     'https://www.airport.kr/ap_ko/1014/subview.do', '2026-12-12'),
    ('선크림',     'CABIN',   'LIMITED',   NULL, true,  '용기마다 100ml 이하, 1L 지퍼백 1개',
     'https://www.airport.kr/ap_ko/1014/subview.do', '2026-12-12'),
    ('선크림',     'ON_BODY', 'LIMITED',   NULL, true,  '용기마다 100ml 이하, 1L 지퍼백 1개',
     'https://www.airport.kr/ap_ko/1014/subview.do', '2026-12-12'),
    ('선크림',     'CHECKED', 'ALLOWED',   NULL, false, NULL,
     'https://www.airport.kr/ap_ko/1014/subview.do', '2026-12-12'),
    ('손소독제',   'CABIN',   'LIMITED',   NULL, true,  '용기마다 100ml 이하, 1L 지퍼백 1개',
     'https://www.airport.kr/ap_ko/1014/subview.do', '2026-12-12'),
    ('손소독제',   'ON_BODY', 'LIMITED',   NULL, true,  '용기마다 100ml 이하, 1L 지퍼백 1개',
     'https://www.airport.kr/ap_ko/1014/subview.do', '2026-12-12'),
    ('손소독제',   'CHECKED', 'ALLOWED',   NULL, false, NULL,
     'https://www.airport.kr/ap_ko/1014/subview.do', '2026-12-12'),
    ('공구',       'CABIN',   'LIMITED',   NULL, false, '총길이 10cm 이하만',
     'https://airsecure.co.kr/sub/sub09_03.php', '2026-12-12'),
    ('공구',       'ON_BODY', 'LIMITED',   NULL, false, '총길이 10cm 이하만',
     'https://airsecure.co.kr/sub/sub09_03.php', '2026-12-12'),
    ('공구',       'CHECKED', 'ALLOWED',   NULL, false, NULL,
     'https://airsecure.co.kr/sub/sub09_03.php', '2026-12-12'),
    ('가위',       'CABIN',   'LIMITED',   NULL, false, '날 길이 6cm 이하만',
     'https://airsecure.co.kr/sub/sub09_03.php', '2026-12-12'),
    ('가위',       'ON_BODY', 'LIMITED',   NULL, false, '날 길이 6cm 이하만',
     'https://airsecure.co.kr/sub/sub09_03.php', '2026-12-12'),
    ('가위',       'CHECKED', 'ALLOWED',   NULL, false, NULL,
     'https://airsecure.co.kr/sub/sub09_03.php', '2026-12-12'),
    ('칼',         'CABIN',   'FORBIDDEN', NULL, false, '위탁 수하물로 보내야 해요',
     'https://airsecure.co.kr/sub/sub09_03.php', '2026-12-12'),
    ('칼',         'ON_BODY', 'FORBIDDEN', NULL, false, '위탁 수하물로 보내야 해요',
     'https://airsecure.co.kr/sub/sub09_03.php', '2026-12-12'),
    ('칼',         'CHECKED', 'ALLOWED',   NULL, false, NULL,
     'https://airsecure.co.kr/sub/sub09_03.php', '2026-12-12')
) AS r(item, location, verdict, max_quantity, volume_dependent, note, source_url, effective_date)
JOIN catalog_item c ON c.name = r.item;

-- 품목마다 대표 용도 하나를 둔다. 여행지별 추천 조건(tag_item)은 별도로 관리한다.
ALTER TABLE catalog_item ADD COLUMN purpose_tag VARCHAR(30);

UPDATE catalog_item
SET purpose_tag = CASE
    WHEN name IN ('상의', '하의', '속옷', '양말') THEN '갈아입을 옷'
    WHEN name = '잠옷' THEN '잠자리'
    WHEN name IN ('겉옷', '후드티') THEN '겹쳐 입기'
    WHEN name IN ('패딩', '목도리', '장갑', '핫팩') THEN '방한'
    WHEN name IN ('반바지', '샌들', '휴대용 선풍기') THEN '더위 대비'
    WHEN name IN ('청바지', '원피스', '벨트') THEN '외출복'
    WHEN name IN ('수영복', '래시가드', '방수팩', '아쿠아슈즈') THEN '물놀이'
    WHEN name IN ('모자', '선글라스', '선크림') THEN '햇빛 차단'
    WHEN name = '운동화' THEN '걷기'
    WHEN name IN ('슬리퍼', '우산', '우비') THEN '비 대비'
    WHEN name IN ('세면도구', '칫솔', '치약') THEN '세면·양치'
    WHEN name IN ('샴푸', '린스', '바디워시') THEN '샤워'
    WHEN name IN ('클렌징폼', '스킨케어') THEN '세안·기초 관리'
    WHEN name IN ('화장품 파우치', '면도기', '빗', '헤어드라이어', '고데기', '손톱깎이') THEN '개인 미용'
    WHEN name = '수건' THEN '물놀이 후 건조'
    WHEN name IN ('콘택트렌즈', '렌즈 세척액', '안경') THEN '시력 보조'
    WHEN name IN ('립밤', '핸드크림', '마스크팩') THEN '보습'
    WHEN name IN ('데오드란트', '생리용품') THEN '개인 위생'
    WHEN name IN ('휴대폰 충전기', '보조배터리', '멀티 어댑터', '멀티탭') THEN '충전·전원'
    WHEN name IN ('이어폰', '헤드폰') THEN '음악·영상'
    WHEN name IN ('카메라', '셀카봉') THEN '사진 촬영'
    WHEN name IN ('노트북', '노트북 충전기') THEN '업무·학습'
    WHEN name IN ('태블릿', '전자책', '책') THEN '독서·영상'
    WHEN name IN ('유심', '포켓 와이파이') THEN '해외 통신'
    WHEN name IN ('여권', '신분증') THEN '신원 확인'
    WHEN name = '지갑' THEN '결제'
    WHEN name = '국제운전면허증' THEN '해외 운전'
    WHEN name IN ('상비약', '밴드') THEN '구급'
    WHEN name IN ('물티슈', '손소독제') THEN '손 위생'
    WHEN name = '휴지' THEN '야외 위생'
    WHEN name = '마스크' THEN '먼지 대비'
    WHEN name = '모기 기피제' THEN '벌레 대비'
    WHEN name = '지퍼백' THEN '분리 보관'
    WHEN name IN ('목베개', '안대', '귀마개') THEN '이동 중 휴식'
    WHEN name = '텀블러' THEN '수분 보충'
    WHEN name IN ('장바구니', '보조 가방') THEN '추가 수납'
    WHEN name = '자물쇠' THEN '잠금·보관'
    WHEN name IN ('세탁 세제', '옷걸이') THEN '세탁·건조'
    WHEN name IN ('손전등', '담요', '돗자리') THEN '야외 생활'
    WHEN name IN ('생수', '컵라면', '과자') THEN '음료·간식'
    WHEN name IN ('휴대용 버너', '부탄가스') THEN '야외 취사'
    WHEN name IN ('필기구', '수첩') THEN '여행 기록'
    WHEN name = '보드게임' THEN '일행 놀이'
    WHEN name IN ('라이터', '전자담배') THEN '점화·흡연 용품'
    WHEN name IN ('공구', '가위', '칼') THEN '작업 도구'
    WHEN name = '스카프' THEN '복장 준비'
    WHEN name = '수영모' THEN '수영장 이용'
END;

-- 위에서 빠진 품목이 있으면 NULL이 남아 마이그레이션이 실패한다.
ALTER TABLE catalog_item ALTER COLUMN purpose_tag SET NOT NULL;
ALTER TABLE catalog_item ADD CONSTRAINT catalog_item_purpose_tag_ck CHECK (purpose_tag ~ '\S');

-- 직전 버전은 품목을 추가할 때 용도 열을 생략한다. 기존 품목의 누락을 먼저 검사한 뒤 기본값을 둔다.
ALTER TABLE catalog_item ALTER COLUMN purpose_tag SET DEFAULT '미분류';

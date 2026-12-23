# 스마트 짐 관리 기술 설계

이 문서는 목표 계약이다. 구현 시 [OpenAPI](../../../backend/openapi.yaml)를 먼저 수정하고 타입을 생성한다. 아래 경로와 이름은 설계 제안이며 현행 경로와 차이는 [원문 21개 API 대조](../../product/smart-packing/contract-review.md)에 남긴다. 운영 설정이나 스키마는 이 문서로 변경되지 않는다.

## 경계와 흐름

~~~mermaid
flowchart TD
  UI[Vue 내 짐과 초기 선택] --> API[인증과 여행 접근 검사]
  API --> CAT[품목 사전과 별칭]
  CAT -->|미연결| CACHE[유효 결과 조회]
  CACHE -->|동의와 예산 확인 후| TEXT[텍스트 후보와 예상값]
  API -->|확인한 사진 한 장| IMG[이미지 인식]
  IMG --> MATCH[서버의 본인 개인 짐 대조]
  MATCH --> REVIEW[사용자 검토]
  REVIEW -->|기존 행| CHECK[체크와 버전 검사]
  REVIEW -->|신규| SAVE[공통 저장]
  UI -->|직접 또는 저장 목록| SAVE
  SAVE --> RULE[운반자별 서버 재판정]
  RULE -->|저장 가능| DB[짐과 집계 갱신]
  DB --> SUG[추천 후보 안내]
~~~

모든 요청에 기존 인증·CSRF·멤버 권한을 적용한다. URL의 여행 ID는 12자 공개 ID, 짐 ID와 표준 품목 ID는 서로 다른 숫자 키다. 계정·운반자는 서버가 확인한다. 타인에게 공개한 개인 짐도 다른 사람의 사진 후보·추천·상세 판정에 포함하지 않는다. 계정별 관리에는 여행 가입이 필요 없다.

## HTTP 계약 초안

접두사는 `/api`, T는 `/trips/{tripId}`다. 서로 다른 경로에서 쓰는 입력은 아래 공통 형식을 따른다. 응답 예시는 필드 의미를 나타낸다.

| 담당 | 요청 | 입력 → 결과 |
|---|---|---|
| S23 | GET, PATCH /me/ai-preferences | PATCH는 channel(TEXT 또는 PHOTO), enabled, noticeVersion 정수 → textEnabled, photoAcknowledged, noticeVersion {text, photo}, available {text, photo}. 서버에서 꺼 둔 항목은 available이 false이고 허용을 받지 않는다. 미선택은 null, 거절은 false, 허용은 true. 사진 전송에는 건별 확인도 필요하다 |
| S24 | GET /catalog/items, POST T/item-analyses | 검색 q 또는 rows(clientRowId, name, quantity, excludeItemId?) → row별 status, catalogItem?, candidates, unitWeightG?, weightSource, availability, unavailableReason?(OpenAPI `AiUnavailableReason`). 물을 조건은 S25의 item-validations가 준다. 여행이 없는 관리 화면은 사전 검색만 수행한다. 응답은 [사전 검색](../api.md#품목-사전-검색-s24)과 [자동 분석](../api.md#짐-자동-분석-s24) |
| S25 | POST T/item-validations | rows(clientRowId, name, catalogItemId?, quantity, excludeItemId?, location?, conditions?) → row별 savable, carriage, findings[], allowedLocations, conditionFields, requiredFields, ruleVersion. 미리보기 결과는 저장 권한이 아니다. 계약은 [API 설계](../api.md#수하물확정반입-검사) |
| S25·26 | 기존 POST T/items, PATCH T/items/{itemId}, GET T/me/carriage-preview, POST T/me/confirmation 확장 | 이름·수량·위치·무게·조건·선택 품목·버전 → 저장 결과와 최신 판정. 확정에는 확인한 경고 및 버전을 보낸다 |
| S27 | GET, POST T/me/item-recommendations | 후보 조회 또는 후보별 SAVE/LATER/EXCLUDE/DISMISS → 최신 처리 결과. 무시와 보류를 구분한다 |
| S28 | GET, POST /me/favorite-items, PATCH, DELETE /me/favorite-items/{id} | 기본값·품목 키·입력 조건 → 본인 목록. 여러 건 저장은 POST rows로 통합한다 |
| S28 | GET /me/recommendation-exclusions, DELETE /me/recommendation-exclusions/{id} | 본인 제외 목록 조회·해제 |
| S28 | 기존 GET, POST T/me/initial-items 확장 및 POST T/items/batch | 최초 선택과 후속 추가 분리. favoriteId와 수정값 → 검증 후 독립 행 저장. 계약은 [API 설계](../api.md#자주-챙기는-짐-s28) |
| S29 | GET T/me/favorite-candidates, POST T/me/favorite-review | 지난 방 후보, 선택 행 또는 SKIP → 성공 시에만 완료. 조회 자체로 완료하지 않는다 |
| S30 | POST T/items/recognize | multipart image 한 장(JPEG·PNG, 5 MiB·1,200만 화소 이하)과 confirmed=true → analysisId(30분), unavailableReason, 행별 인식 이름·수량?, 불확실 여부, 후보 itemId·version. 파일 URL·다른 멤버 행은 반환하지 않는다 |
| S31 | POST T/items/scan-confirm | requestId, analysisId, 검토 결과 rows → 행별 상태와 최신 확정 여부. 기존 POST T/items/{itemId}/check의 권한·버전 규칙을 재사용한다 |

~~~json
{
  "requestId": "r-17",
  "analysisId": "a-42",
  "rows": [
    {"clientRowId":"a","action":"CHECK","itemId":31,"version":4},
    {"clientRowId":"b","action":"CREATE","name":"선크림","quantity":1,"location":null}
  ]
}
~~~

~~~json
{
  "rows": [
    {"clientRowId":"a","result":"CHECKED","itemId":31},
    {"clientRowId":"b","result":"CREATED","itemId":52,"findings":["CONDITION_REQUIRED"]}
  ],
  "confirmationCleared":true
}
~~~

- 200 일괄 결과는 CHECKED, ALREADY_CHECKED, CREATED, HELD, REJECTED, FAILED를 구분한다. 등록 성공과 조건 미해결은 서로 다른 축이다. 실패 행 재시도에서는 성공 행을 다시 보내지 않는다.
- 요청 전체의 인증·권한·방 상태를 먼저 검사한다. 기존 오류 포맷으로 401/403/404, 단건 버전 충돌 409와 최신 값, 파일 크기 413·형식 415, 외부 호출 한도 429로 구분한다. S24 자동 분석은 429 대신 200과 줄마다 상태로 알린다. AI OFF·거절·한도·시간 초과는 직접 입력 가능하다는 상태를 UI에 전달한다. 내부 판정 자체가 실패하면 허용으로 추정하지 않는다.
- 서버는 사용자·여행·동작·requestId·clientRowId를 고유하게 관리한다. 같은 키에 다른 본문은 충돌, 같은 본문은 이전 결과를 반환한다. 실패 재시도와 명시적인 새 등록을 구분한다. 사용자·여행에 묶인 짧은 수명의 분석 식별자만 사용하고 사진과 전체 모델 응답은 저장하지 않는다.
- 일괄 반영은 방 접근과 변경을 직렬화한 뒤 행별 저장점으로 실패를 분리한다. 최신 권한 상실이면 전체 중단한다. 운반자별 잠금 순서를 고정하고 같은 요청에서 앞서 저장한 행도 합산한다. 확정 해제·이력 갱신은 성공 행과 같은 트랜잭션이다. 외부 AI 호출 중 DB 잠금을 유지하지 않는다. 동시 생성으로 후보가 달라지면 재대조 후 확인이 필요한 행을 보류한다.

## 데이터와 이전 절차

| 단위 | 설계와 불변 조건 |
|---|---|
| item / required_item_state | 기존 quantity·weight_g·location·checked·version 유지. weight_source, registration_source, 조건 입력(conditions)을 추가한다. 규칙 버전은 품목·노선의 검토 기록에 둔다. 필수 짐은 멤버별 값을 격리한다. CABIN, CHECKED, ON_BODY와 null 유지. 별도 준비 수량 없음 |
| catalog_item / catalog_alias / carriage_rule | 기존 #267의 검토 상태와 위치·노선·한도·출처를 재사용한다. 조건 정의와 유효 기간·검토일·버전을 확장한다. 한 규칙의 적용 기간 중복을 검사한다 |
| 분석 캐시 | 기존 catalog_suggestion은 후보 ID만 저장한다. 일반 품목으로 검토된 키·모델·지시문·사전 버전별 추정치를 별도 관리한다. 개인 이름은 공통 캐시에서 제외한다. 검토한 키를 정하는 방법이 없는 동안 S24의 결과는 계정별로 서버 메모리에 1시간만 둔다. 판정은 캐시하지 않는다 |
| 추천 집계 | 서버에 저장된 여행방 분류로 실제 방만 집계한다. 모의 방은 반복·종료 추천과 노출·완료 이력 생성에서 제외한다. userId, tripId, identityKey 유일. 표준 ID 우선, 없으면 사용자 범위의 정규화 이름. 등록 출처와 유효 행 존재를 분리해 마지막 삭제·이름 변경·재연결 시 이전 키와 새 키를 다시 계산한다. 같은 여행 중복 병합은 집계에만 적용한다 |
| 저장 목록과 제외 | 계정·키 유일. 가장 늦은 등록 시각과 동률 시 큰 행 ID를 기본값으로 복사한다. 수량·위치·무게·추가 정보만 재사용하고 체크·판정은 버린다. 저장 삭제와 자동 제외를 원자 처리한다 |
| 노출·종료 처리 | 계정·방·키별 즉시 노출/무시/보류, 계정·방별 종료 처리 유일. 경합 시 조건부 기록으로 한 번 표시한다. 종료 처리 실패는 재시도 가능하게 한다 |
| 동의·사용량 | 계정·채널·안내 버전과 변경 시각, KST 일자별 사용량 및 월 비용 예약·정산을 분리한다. 오래된 안내 버전이면 외부 호출을 막는다 |

1. Flyway 신규 버전에서 nullable 필드와 인덱스를 추가한다. 기존 짐의 출처는 UNKNOWN으로 남기고 신규 집계의 적용일을 고정한다. 과거 수량·체크·확정·공개 상태를 이전 전후 비교한다.
2. 읽기 호환 서버 → OpenAPI 생성 클라이언트 → 기능별 내부 계정 → 베타 순이다. 이전 클라이언트가 보내지 않은 조건을 덮어쓰지 않는다. 비활성화 시 기존 화면으로 돌아가며 저장 데이터를 지우지 않는다.
3. 방 탈퇴·삭제·회원 삭제·RetentionCleanup에 집계와 제외·이력 처리를 연결한다. 모의 여행방의 기존 별도 정리 일정도 따른다. 요청 추적 값에 이름·사진·조건·인증 정보를 넣지 않는다.

## 반입 규칙과 검증

[기존 출처 검토](../ai-carriage-sources.md)와 [인천공항 안내](https://www.airport.kr/ap_ko/906/subview.do)를 대조한다. 배터리 용량은 숫자로만 받고, 판정은 100Wh 이하, 100Wh 초과~160Wh 이하, 160Wh 초과로 겹치지 않게 나눈다. 구간만으로 허용을 확정하지 않는다. 출발지·시행일·조건이 불명확하거나 항공사별 승인에 의존하면 직접 확인 안내로 남긴다. 시안·과거 공지를 모든 노선의 현재 한도로 사용하지 않는다.

- 소스 파일에 규칙 ID, 노선, 위치, 합산 키, 비교 연산자와 단위, 한도, 출처, 효력 기간과 검토자를 기록한다. 규칙별로 경계 미만·같음·초과, 공백과 기간 만료를 테스트한다. 필요한 입력 누락은 추가 정보 필요, 출처 불명은 직접 확인이다.
- 전면 금지 → 위치·조건·수량 오류 → 필수 조건 → 직접 확인 → 충족 순으로 우선 안내하되 모든 사유를 보존한다. 노선·담당자·위치 변경 시 재검사한다. 알 수 없는 모델 코드를 허용 근거로 쓰지 않는다.

## 운영 전환과 복구

- 기존 수동 후보 요청은 유지 호환하고 S24에서 자동 분석을 분리한다. 텍스트·사진의 동의와 OFF 설정을 서버에서도 검사한다. 사진만 허용한 사용자의 인식 이름을 텍스트 모델에 추가 전송하지 않는다. 카메라에서 돌아오면 세션과 방 접근 권한을 재확인한다.
- 운영에서 GMS 기본 주소가 남아 있으면 신규 외부 기능을 켜지 않는다. [기존 공지 절차](../privacy-beta.md)에 따라 업체·전송 항목·국외 처리·삭제 조건을 반영하고 7일 전 공지 이력을 확인한다. [OpenAI 데이터 처리 문서](https://developers.openai.com/api/docs/guides/your-data)에 따르면 기본 오남용 모니터링 로그는 예외를 제외하고 최대 30일 남을 수 있다. store=false와 서버 즉시 삭제만으로 외부 삭제를 보장하지 않는다. 실제 계약·계정·엔드포인트 및 이미지 예외를 공개 전 다시 확인한다.
- 촬영 이미지는 방향 보정·재인코딩 후 JPEG 등 지원 형식으로 전송한다. 서버에서 실제 포맷·픽셀·용량을 검사한다. 원본과 임시 URL은 로그·서비스 워커·브라우저 영속 캐시에서 제외한다. 기기 원본은 삭제하지 않는다. 장애 시 1시간 이내 정리를 합성 파일로 검증한다. 허용 포맷·최대 크기는 P0 실측으로 정한다.
- 계정 일일 한도와 서비스 전체 월 예산을 모델 호출 직전에 원자 예약한다. 최대 입력·출력·이미지 비용과 적용 환율을 기준으로 잔액을 초과할 요청은 보내지 않고 실측치로 정산한다. 비용표 미설정 시 차단한다. 예약 합계가 월 예산 80%를 넘거나 도달하면 경보를 남긴다. 사용량을 모르면 예약을 유지한다. 최대 입력은 사진이면 모델의 최대 입력 토큰, 글자만 보내면 보낸 글의 UTF-8 바이트 수(스키마는 두 배)에 1,000을 더한 값이고 모델의 최대 입력을 넘지 않는다. 기존 수동 검색도 텍스트 한도에 포함하며, 현재 안내에서 허용한 계정만 보낸다. 동일 분석의 진행 중 중복은 단일 서버에서 제외한다.
- 담당 운영자가 사진·추천·텍스트·새 규칙을 독립적으로 중단할 수 있게 한다. 과금 급증·권한 누락·이미지 잔존·금지 오허용이면 관련 기능 즉시 중단 → 이전 검증 규칙 또는 직접 입력으로 복귀 → 데이터 무결성 및 삭제 확인 → 합성 회귀 후 재개한다. 새 규칙 중단을 무조건 허용으로 연결하지 않는다.

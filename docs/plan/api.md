# API 설계: naneozim 12/18

**작성일**: 2026-12-09 · **상태**: 12/18 범위 확정 (2026-12-09) · **근거**: [GLOSSARY](../../GLOSSARY.md) · [데이터 모델](data-model.md) · [컨벤션 5장](conventions.md#5-api-약속) · [스토리](../product/stories.md) · [12/18 흐름](../design/flows.md) · [결정 기록](../decisions/log.md)

OpenAPI 명세 [`backend/openapi.yaml`](../../backend/openapi.yaml)가 계약이고(conventions 5장), 이 문서는 그 명세의 설계 의도와 규칙(권한, 보는 사람 기준, 동시성, 테스트)을 담는다. 필드 이름과 타입은 명세를 따른다. 정한 이유는 [결정 기록](../decisions/log.md)에 있다.

## 공통

- **경로:** 모두 `/api`로 시작한다. 아래 표에서는 `/api`를 생략하고, 여행방 ID는 `{t}`로 쓴다. 짐과 지출은 여행방 아래에 둔다(`/trips/{t}/items/{id}`, `/trips/{t}/expenses/{id}`).
- **인증:** 카카오 로그인 후 세션 쿠키([ADR 0003](../decisions/adr/0003-session-cookie-over-jwt.md)). 로그인이 없으면 401 `UNAUTHENTICATED`. 바꾸는 요청(POST·PUT·PATCH·DELETE)은 `XSRF-TOKEN` 쿠키 값을 `X-XSRF-TOKEN` 헤더로 보낸다. 로그인한 요청에서 없거나 틀리면 403 `FORBIDDEN`. 로그인이 없으면 CSRF 검사보다 먼저 401 `UNAUTHENTICATED`. 세션은 남았는데 계정이 지워졌으면 `GET /me`, `POST /trips`, `POST /invites/{token}/join`, `POST /feedback`, `/me/favorite-items`도 401 `UNAUTHENTICATED`다(#467). 이 확인은 서비스에서 하므로 요청 본문의 모양이 틀리면 400이 먼저다. `POST /trips`, 참여, `POST /feedback`은 `app_user` 행을 `trip`보다 먼저 `FOR SHARE`로 잠가, 지우는 중인 계정에 새 기록을 붙이지 않는다.
- **운영 주소(명세 밖):** `GET /actuator/health`는 배포 뒤 확인용으로 로그인 없이 200 `{ "status": "UP" }`, 내려가 있으면 503 `{ "status": "DOWN" }`만 준다(이 주소만 `ErrorResponse`가 아니다). 그 밖의 `/actuator/**`는 로그인이 없으면 401, 있으면 403 `FORBIDDEN`. 프론트는 부르지 않는다.
- **여행방 ID:** `{t}`와 응답의 여행방 ID는 DB 순번이 아니라 공개 ID(12자 문자열, `[A-Za-z0-9_-]{12}`)다([ADR 0009](../decisions/adr/0009-trip-public-id.md)). 짐·지출·멤버 ID는 숫자다.
- **멤버 확인:** 경로의 `{t}`에서 확인한다. `/trips/{t}/**`는 컨트롤러보다 먼저 인터셉터가 공개 ID로 방을 찾아 한 번 더 보므로, 멤버가 아니면 본문이 틀려도 400보다 404가 먼저다(순서: 401 → CSRF 403 → 404 → 400). 모양이 틀리거나 없는 `{t}`(옛 숫자 주소 포함)도 404 `TRIP_NOT_FOUND`이고, 허용하지 않는 메서드는 멤버 확인 전에 405다. 짐·지출이 그 여행방 것인지도 확인한다.
- **없음과 권한 없음:**
  - 멤버가 아닌 여행방은 404 `TRIP_NOT_FOUND`
  - 다른 멤버의 개인 짐을 고치거나 지우거나 체크하면 공개 여부와 관계없이 404 `ITEM_NOT_FOUND`
  - 멤버이고 대상이 보이는데 권한만 없으면 403 (예: 남의 지출 수정, 구매 지출이 있는 공용 짐 삭제)
- **보는 사람 기준 응답:** 응답은 보는 멤버에 따라 조립기 한 곳에서 만든다([ADR 0004](../decisions/adr/0004-viewer-scoped-responses.md)). 짐을 아무 조건으로나 꺼내는 일반 목록 API는 두지 않는다.
- **새로고침:** 보이는 화면이 자기 GET을 5초마다, 화면으로 돌아오면 바로 다시 부른다. 응답은 매번 전체를 보낸다([ADR 0005](../decisions/adr/0005-polling-before-realtime.md)).
- **조회 비용:** 홈의 진행률·필수 미체크·가방 남은 정도는 멤버마다 따로 묻지 않고 여행방 단위 `GROUP BY member` 쿼리로 한 번에 구한다. 기준 데이터(품목, 반입 규칙)는 SQL로 직접 고치므로 메모리에 캐시하지 않는다.
- **패키지:** 의존 방향과 흐름·조립기 위치는 [ADR 0007](../decisions/adr/0007-package-dependency-direction.md).
- **오류 모양, 상태 코드, 키 이름, 단위:** [conventions 5장](conventions.md#5-api-약속)을 따른다.

## 화면 → API 지도

### 로그인·진입
| 화면 | API |
|---|---|
| 카카오 로그인 `[시스템]` | `GET /auth/kakao/login?redirect=…` → 302, `GET /auth/kakao/callback` |
| 사이트 열기 (S3) | `GET /me` → `lastTripId`가 있으면 그 방 홈, 없으면 여행방 만들기. 401이면 첫 방문 소개, 그 밖의 오류는 다시 시도 화면 |
| 여행방 만들기 · 처음 진입 / 기본 | `POST /trips` |
| 여행방에 들어감 (홈을 열 때 한 번) | `POST /trips/{t}/visits` → `member.last_opened_at` |

### 참여
| 화면 | API |
|---|---|
| 초대 미리보기 / 인원 마감 / 열 수 없는 링크 | `GET /invites/{token}` (로그인 없이) |
| 이름 입력 · 처음 / 중복 오류 | `GET /invites/{token}/members` (로그인 필요), `POST /invites/{token}/join` |
| 여행방 홈 · 방장 혼자 → 초대 | `GET /trips/{t}/invite` (멤버 누구나). 브라우저 공유 창, 없으면 복사([fe_log 12/13](../decisions/fe_log.md#2026-12-13)) |

### 홈·공용 짐
| 화면 | API |
|---|---|
| 여행방 홈 / 챙긴 짐 펼침 / 방장 혼자 | `GET /trips/{t}` |
| 내 여행 (#417) | `GET /me/trips` |
| 내 계정 (#417) | `GET /me`의 이메일, `POST /auth/logout` |
| AI 전송 설정 (#437) | `GET /me/ai-preferences`로 채우고 바꾼 항목만 `PATCH /me/ai-preferences`. 안내 버전이 달라 400이면 다시 부른다 |
| 자주 챙기는 짐 관리 (S28) | `GET`·`POST /me/favorite-items`, `PATCH`·`DELETE /me/favorite-items/{id}`. 이름 검색은 `GET /catalog/items`. 추천 제외는 `GET /me/recommendation-exclusions`, `DELETE /me/recommendation-exclusions/{id}`. 여행에 다시 추가하기는 전체보기를 `GET /trips/{t}/me/initial-items`의 `candidates`로 채우고 `POST /trips/{t}/items/batch` |
| 내 정보 · 방 정보 (#417·#496·#626) | `GET /trips/{t}`. 내 정보는 접근 권한만 확인하고, 방 정보는 여행 정보와 멤버를 함께 보인다 |
| 여행 정보 수정 (#432, #720) | `GET /trips/{t}`로 채우고 `PUT /trips/{t}`로 저장. `coverId`는 1~20이면 변경, null이면 해제, 생략하면 유지 |
| 공용 짐 추가 | `POST /trips/{t}/items` (`category: SHARED`), 예상 무게는 `GET /trips/{t}/me/carriage-preview` |
| 담당자 선택 / 담당 비우기 확인 | `POST /trips/{t}/items/{id}/assignee` |
| 홈의 체크 상자 | `POST /trips/{t}/items/{id}/check` |
| 공용 짐 수정 | `PATCH /trips/{t}/items/{id}` |
| 공용 짐 삭제 확인 | `DELETE /trips/{t}/items/{id}` (구매 지출도 함께 지운다) |
| 구매 금액 입력 | `POST /trips/{t}/expenses`에 `itemId`를 넣는다 (따로 API 없음) |
| 다른 멤버의 짐 | `GET /trips/{t}/members/{memberId}/items` |

### 내 짐
| 화면 | API |
|---|---|
| 내 짐 · 종류별 / 가방별 / 허용량 없음 / 확정 후 | `GET /trips/{t}/me/items` (짐마다 세 위치의 반입 판정 포함) |
| 내 짐 · 끄는 중 (가방별·종류별) | 부르지 않음. 놓으면 `PATCH /trips/{t}/items/{id}` |
| 내 짐 추가 · 개인 / 필수 | `POST /trips/{t}/items`, 저장 전 판정은 `GET /trips/{t}/me/carriage-preview?name=&quantity=` |
| 내 짐 수정 · 개인 / 필수 (개인 짐 공개 설정 포함) | `PATCH /trips/{t}/items/{id}` |
| 개인 짐 / 필수 짐 삭제 확인 | `DELETE /trips/{t}/items/{id}` |
| 체크 상자 | `POST /trips/{t}/items/{id}/check` |
| 수하물 허용량 · 직접 입력 / 바꾸면 확정 풀림 | `PUT /trips/{t}/me/baggage` |
| 목록 확정 → 확인할 짐 시트 → 확정 후 / 확정 취소 | `POST` · `DELETE /trips/{t}/me/confirmation` |

### 경비
| 화면 | API |
|---|---|
| 경비 · 정산 접힘 / 펼침 / 지출 없음 | `GET /trips/{t}/expenses` (지출 목록, 여행 금액, 정산) |
| 지출 추가 · 입력 전 / 남는 원 / 금액 오류 | `POST /trips/{t}/expenses` |
| 지출 상세 / 고치는 중 / 읽기 전용 / 동시 수정 충돌 | `GET` · `PATCH /trips/{t}/expenses/{id}` |
| 지출 삭제 확인 (일반 / 구매 지출) | `DELETE /trips/{t}/expenses/{id}` |

## 묶음별 세부

차례: 여행방·초대·참여 → 짐 → 수하물·확정·반입 검사 → 담당·구매 → 경비·정산. 정한 묶음부터 채운다.

### 여행방·초대·참여

| 메서드·경로 | 누가 | 요청 → 응답 | 오류 | 동시성 | 근거 |
|---|---|---|---|---|---|
| `GET /auth/kakao/login?redirect=` | 누구나 | → 302 카카오. `redirect`는 같은 사이트의 경로만 받고, 아니면 `/` | | | SP1 |
| `GET /auth/kakao/callback` | 카카오 | 세션을 만들고 302로 `redirect`. 로그인을 취소하면 로그인 없이 `redirect`(미리보기)로 | 실패 시 302 `/?loginError` | | S3, NT10 |
| `POST /auth/logout` | 로그인 | → 204. 이 브라우저의 세션만 끝내고 CSRF 토큰을 새로 준다. 다른 기기와 카카오 로그인은 그대로다 | 401 | | #425 |
| `GET /me` | 로그인 | → `{ lastTripId \| null, email \| null }`. 이메일은 현재 로그인에서 제공에 동의한 본인의 카카오계정 이메일이다. 마지막 방은 나가지 않았고 닫히지 않은 방 중 `last_opened_at`이 가장 늦은 방. 연 적이 없는(`NULL`) 방은 뒤, 그끼리는 나중에 참여한 방 먼저 | 401 `UNAUTHENTICATED` | | S3, NT75 |
| `GET /me/ai-preferences` | 로그인 | → 현재 안내 기준 textEnabled, photoAcknowledged, noticeVersion {text, photo}, available {text, photo}. 선택 기록이 없거나 해당 안내가 바뀌면 그 선택만 null. available은 서버에서 그 항목의 AI를 켜 두었는지이고 한도는 보지 않는다 | 401 | | S23 |
| `PATCH /me/ai-preferences` | 로그인 | channel(TEXT 또는 PHOTO), enabled(boolean), noticeVersion(해당 항목의 정수) → GET과 같음 | 400 INVALID_INPUT(안내 버전 불일치, 꺼 둔 항목의 허용 포함. 거절은 꺼 두어도 저장), 401, 403 | 계정 행 잠금 후 항목별 upsert | S23 |
| `GET /me/trips` | 로그인 | → `{ trips: [{ trip: TripSummary, memberCount, isHost }] }`. `isHost`는 내가 그 방의 방장인지다. 나가지 않았고 닫히지 않은 방, 출발일이 빠른 순. 진행 중·다가오는·지난 여행은 화면이 날짜로 나눈다 | 401 | | S3, #425 |
| `POST /trips` | 로그인 | `{ tripName?, destination, route, startDate, endDate, hostName, coverId?, betaCohort? }` → 201 `{ tripId }`. 한 트랜잭션에서 trip(방장 NULL) → 방장 member → `host_member_id`, 초대, 기본 목록(노선 기준: 공용 짐, 필수 짐과 방장의 값, 방장의 개인 짐), `last_opened_at` | 400 `INVALID_INPUT`(UUID가 아닌 멱등키 포함) | 선택 헤더 `Idempotency-Key: <uuid>`(#749). 같은 사용자가 같은 키로 다시 보내면 값이 달라도 처음 만든 방을 200으로(본문 형식이 틀리면 400). 키는 사용자마다 따로고, 실패한 요청의 키는 남지 않는다. 없으면 보낼 때마다 새 방이다. 프론트는 요청 중 버튼을 잠그고, 답을 받지 못해 다시 보낼 때는 같은 키를 쓰며, 방을 받은 뒤에는 다시 보내지 않고 그 방으로 간다 | S1, S5, NT01~03, NT14, NT54. `betaCohort`(`REAL`·`DEMO`, 없으면 `REAL`)는 베타 집계용이다(#338) |
| `POST /trips/{t}/visits` | 멤버 | → 204. `last_opened_at = now` | 404 `TRIP_NOT_FOUND` | | S3, NT75 |
| `GET /trips/{t}` (홈) | 멤버 | → `trip { id, destination, route, startDate, endDate, dDay, betaCohort \| null }`, `me { memberId, isHost }`, `members [{ memberId, name, isHost, … }]`. `dDay`는 Asia/Seoul 기준으로 서버가 계산. `betaCohort`는 이용 분석에 붙이는 방의 분류로 `GET /me/trips`·내 짐·참여 응답에도 있고 방 멤버만 받는다. 분류가 생기기 전에 만든 방은 null이다(#707). 진행률·가방·공용 짐·여행 금액은 뒤 묶음 | 401, 404 | | S1, S3, NT08, NT09 |
| `GET /trips/{t}/invite` | 멤버 | → `{ inviteUrl }`. 도메인 환경변수로 만든다. 공유 문구는 프론트가 만든다 | 404 | | S2, NT04~06 |
| `GET /invites/{token}` | 누구나 | → `{ destination, startDate, endDate, full, joinedTripId \| null }`. `joinedTripId`는 로그인한 사람이 이미 멤버일 때만 | 404 `INVITE_NOT_FOUND` | | S3, NT06, NT07, NT12 |
| `GET /invites/{token}/members` | 로그인 | → `{ memberNames, full, joinedTripId \| null }` | 401, 404 | | S3 |
| `POST /invites/{token}/join` | 로그인 | `{ name }` → 201 `{ tripId, memberId, betaCohort \| null }`. 이미 멤버면 200과 같은 응답(이름 검사 안 함). 필수 짐 값 행과 `last_opened_at`을 함께 만든다. 개인 짐은 아래 '처음 짐 고르기'에서 고른다 | 400 `INVALID_INPUT`, 409 `MEMBER_NAME_DUPLICATE` · `TRIP_FULL`, 404, 401 | `trip` 행을 잠그고 인원과 이름을 센다 | S3, S5, NT09, NT11~13 |

- **보는 사람에 따라 빠지는 것:** 미리보기는 멤버 이름·인원·금액·짐을 담지 않는다(`full`만). 이름 입력 조회는 이름만 담는다.
- **입력 규칙:** 여행명은 앞뒤 공백을 지운 1~30자, 여행지는 1~20자, 이름은 1~10자(코드 포인트로 센다)이고 나가지 않은 멤버끼리 겹치지 않는다.

### 짐

공용 짐의 담당자·체크·구매는 '담당·구매', 반입 판정·무게 합계·확정은 '수하물·확정·반입 검사'에서 덧붙인다.

**`Item`** (분류마다 쓰지 않는 필드는 `null`)

```
{ id, category, name, quantity, weightG, weightEstimated, location, checked, version,
  conditions,        // 추가 조건(S25). 아는 것이 없으면 null
  visible,           // 개인 짐만
  needsPurchase,     // 공용 짐만
  assigneeMemberId } // 공용 짐만
```

필수 짐은 보는 사람 자신의 값(수량·무게·위치·체크)을 담는다. 다른 멤버의 값은 담지 않는다.

| 메서드·경로 | 누가 | 요청 → 응답 | 오류 | 동시성 | 근거 |
|---|---|---|---|---|---|
| `POST /trips/{t}/items` | 멤버 | `{ category, name, quantity?, weightG?, weightEstimated?, location?, visible?, needsPurchase?, assigneeMemberId?, catalogItemId?, conditions? }`, 선택 헤더 `Idempotency-Key`(UUID) → 201 `Item` + `findings`. 같은 키로 이미 만들었으면 200. 개인 짐은 부른 사람이 주인. `catalogItemId`(이름 확인에서 고른 품목)를 보내면 이름으로 찾지 않고 그 품목으로 정하고 이름은 그대로 둔다(사전에 없는 ID면 400). 필수 짐은 부른 사람의 값 행과 다른 멤버의 기본값 행을 만들고 모두의 확정을 푼다. 무게가 없으면 품목과 맞춰 예상 무게를 채운다 | 400 `INVALID_INPUT`, 409 `CARRIAGE_PROHIBITED`(+`latest`: 위치별 판정) · `IDEMPOTENCY_KEY_REUSED`, 404 `ITEM_NOT_FOUND`(그 키로 만든 짐을 지움) | 같은 멤버·같은 키는 한 번만 만든다. 동시에 오면 뒤의 요청이 기다렸다가 200을 받는다. 잠금을 기다리는 동안 부른 사람이 나갔으면 만들지 않고 404(#467, #484) | S5, S19, NT15, NT25 |
| `PATCH /trips/{t}/items/{id}` | 공용·필수는 누구나, 개인은 주인만 | `{ version, name?, quantity?, weightG?, weightEstimated?, location?, visible?, needsPurchase?, category?, assigneeMemberId?, catalogItemId?, conditions? }` → 200 `Item` + `findings`. `catalogItemId`를 보내면 그 품목으로 정하고, `null`이면 고른 품목을 잊고 이름으로 다시 찾는다. 보내지 않으면 `name`을 바꿀 때만 이름으로 다시 찾는다. 필수 짐의 `name`과 `catalogItemId`는 모두에게, 나머지는 부른 사람의 값만 바뀐다. `assigneeMemberId`는 공용 짐만(다른 짐은 `null`이어도 400): 보내지 않으면 그대로, `null`은 미정, ID는 이 방의 활성 멤버(지금 담당자와 같으면 그대로). 담당자가 바뀌면 담당자 정하기처럼 `checked = false`, 위치는 새 담당자의 기본값(보낸 `location`보다 앞선다) | 404 `ITEM_NOT_FOUND`, 409 `ITEM_VERSION_CONFLICT`(+`latest`) · `CARRIAGE_PROHIBITED`(+`latest`: 위치별 판정), 400 `INVALID_INPUT` | `item.version`. 필수 짐의 내 값은 `version`을 올리지 않는다. 확정을 다시 검사할 멤버(공용 짐의 담당자, 필수 짐의 이름·품목 변경이면 모두)의 행을 ID 순서로 잠근다. 기다리는 동안 부른 사람이 나갔으면 404 `TRIP_NOT_FOUND`(#484) | S5, S6, S17, S19, NT15, NT16, NT19, NT23 |
| `DELETE /trips/{t}/items/{id}` | 공용·필수는 누구나, 개인은 주인만 | → 204. 필수 짐은 모든 멤버의 값 행을 함께 지운다 | 404 | `trip` 행을 먼저 잠근다. 기다리는 동안 부른 사람이 나갔으면 지우지 않고 404(#473). 확정을 다시 검사할 모든 멤버의 행을 ID 순서로 잠근다(공용 짐은 짐보다 먼저, 필수 짐은 짐 뒤에) | S5, NT15, NT16 |
| `POST /trips/{t}/items/recognize` | 멤버 | multipart `image`(JPEG·PNG 한 장, 5 MiB·1,200만 화소 이하)와 `confirmed=true` → 200 `{ analysisId, rows, unavailableReason }`. 행마다 인식한 이름·수량·불확실 여부와 맞는 짐 후보(ID·`version`)를 준다. 분석하지 못하면 오류가 아니라 200에 `unavailableReason`을 담고 `analysisId`는 `null`이다 | 400 `INVALID_INPUT`, 401, 404 | 본인의 개인 짐만 대조하고 아무것도 바꾸지 않는다. 사진은 메타데이터를 버리고 다시 인코딩해 보낸다 | S30 |
| `POST /trips/{t}/items/scan-confirm` | 분석한 멤버 | 분석 ID·요청 ID와 검토한 행 → 200 행별 결과·확정 여부 | 400(만료·같은 키의 다른 내용), 401, 404 | 본인의 개인 짐만 체크한다. 신규 PHOTO가 성공해야 확정을 해제한다. 실패 행은 새 요청으로 보낸다 | S31 |
| `POST /trips/{t}/items/{id}/check` | 개인은 주인, 필수는 각자 자기 값 | `{ checked }` → 200 `Item` | 400 `INVALID_INPUT`, 404 | 자기 것만 바꾼다. 개인 짐과 필수 짐의 내 값은 `version`을 올리지 않는다. 기다리는 동안 부른 사람이 나갔으면 404 `TRIP_NOT_FOUND`(#484) | S8 |
| `GET /trips/{t}/me/items` | 멤버 | → `{ items: Item[] }`. 내 개인 짐, 필수 짐(내 값), 내가 가져가는 공용 짐 | 404 | | S8 |
| `GET /trips/{t}/members/{memberId}/items` | 멤버 | → `{ sharedItems: [{ name, quantity, weightG, checked, … }], visibleItems: [{ name, quantity, weightG }], privateWeightG, uncheckedRequiredItemNames }`. 자기 `memberId`도 같은 규칙 | 404 `TRIP_NOT_FOUND`, 404 `NOT_FOUND`(그 방의 나가지 않은 멤버가 아닌 `memberId`) | | S8, S17, NT17, NT18 |

- **보는 사람에 따라 빠지는 것:** 다른 멤버의 짐에서 비공개 짐은 쿼리 단계에서 `SUM`만 가져온다(이름·수량·물품별 무게 없음). 합계가 int 범위를 넘으면 int 최댓값으로 자른다. 공개 짐과 필수 짐의 체크 여부는 담지 않는다. 공용 짐의 체크는 모두에게 공개한다.
- **충돌:** 짐 행마다 `version` 하나. 바뀐 값이 없는 수정은 200이고 `version`이 그대로다. 409를 받으면 프론트는 "다른 멤버가 먼저 바꿨어요" 토스트를 띄우고 `latest`로 폼을 다시 채운다.
- **분류:** 추가할 때만 정한다. 수정할 때 `category`는 생략하거나 기존 분류와 같은 값만 보낸다. 다르면 400 `INVALID_INPUT`이고 함께 보낸 다른 값도 반영하지 않는다.
- **확정이 풀리는 경우 (S19):** 본인의 짐·수량·무게·위치·추가 조건 변경과 개인 짐 삭제는 그 사람만. 필수 짐 추가와 국내·국제 변경(`PUT /trips/{t}`)은 모두. 공용 짐 배정이나 공용 짐의 이름·수량·무게·위치·추가 조건 변경으로 새 차단·경고가 생기면 담당자의 확정을, 필수 짐의 이름·품목 변경으로 생기면 그 멤버마다 확정을 푼다. 공용 짐을 넘기거나 미정으로 돌리거나 지우면 챙기던 담당자를, 필수 짐을 지우면 모든 멤버를 같은 기준으로 다시 검사한다. 확인하고 확정한 경고의 내용(수량, 초과 무게)이 바뀐 것도 새 경고이고, 초과가 줄어든 경우도 같다. 경고가 모두 없어지거나 영향이 없으면 그대로 둔다. 체크와 공개 변경은 풀지 않는다. 규칙 변경은 내 짐 조회와 확정에서 즉시 검사하고 공유 화면용 확정은 매분 변경을 감지해 다시 검사한다.
- **입력 규칙:** 이름은 앞뒤 공백을 지운 1~20자, 수량 1 이상, 무게 0 이상(g)이고 둘 다 상한은 없다. 품목은 정규화한 이름(NFC, 공백 없이, 영문 소문자)으로 `catalog_alias`에서 찾는다. 이름을 바꾸면 품목을 다시 찾고, 예상 무게는 새 품목의 예상 무게로 바꾼다(맞는 품목이 없으면 비운다). 직접 넣은 무게는 그대로 둔다. 보낸 `weightG`는 직접 넣은 무게로 저장하고, `weightEstimated: true`를 함께 보내면(자동 분석의 AI 무게, S24) 예상 무게로 저장한다. 품목 사전과 맞는 짐이면 보낸 무게 대신 품목의 예상 무게를 저장한다(S25). `weightG` 없이 `true`면 400이다. 위험 품목과 맞는 짐은 위치를 넣지 않으면 `null`로 둔다.
- **추가 조건 (S25):** `conditions { batteryWh, batteryMah, batteryVoltage, containerMl, aerosol, bladeLengthCm, toolType, toolLengthCm }`는 모두 선택이고 모르면 비운다. 수정에서 보내지 않으면 그대로, 보내면 통째로 바꾸고 `{}`면 비운다. 이름이나 품목을 바꿔 다른 품목이 되면 비운다. 길이·Wh·mAh·V는 0보다 크고 소수 둘째 자리까지, `containerMl`은 1~100,000이다. 필수 짐의 조건은 부른 사람의 값이다.
- **저장할 때 다시 검사 (S25):** 수량과 관계없이 세 위치가 모두 확실히 금지인 짐은 추가하거나 그렇게 고칠 수 없다(409 `CARRIAGE_PROHIBITED`). 실제로 챙기는 사람이 비행기를 탄다고 정했을 때만 막는다. 이미 저장한 금지 짐의 다른 값, 담당자 정하기, 항공편 없음, 허용량을 정하지 않은 멤버, 담당자가 없는 공용 짐은 막지 않는다. 필수 짐은 부른 사람의 비행 여부로 본다. `version`이 다르면 409 `ITEM_VERSION_CONFLICT`가 먼저다. 그 밖의 사유는 저장하고 `findings`로 준다. 사진 확정(`scan-confirm`)의 신규 행도 같은 기준으로 보고, 막은 행은 409 대신 `REJECTED`로 알린다.
- **`findings` (S25):** 커밋한 뒤 내 짐 전체로 다시 본 사유 코드다. 정한 위치의 것이고, 위치 미정이면 어느 위치를 골라도 남는 것만 준다. 부른 사람이 챙기지 않는 공용 짐과 항공편 없음이면 `null`이다.

### 수하물·확정·반입 검사

| 메서드·경로 | 누가 | 요청 → 응답 | 오류 | 동시성 | 근거 |
|---|---|---|---|---|---|
| `PUT /trips/{t}/me/baggage` | 본인 | `{ noFlight, cabinAllowanceG?, checkedAllowanceG?, bagWeightG? }` → 200 `Baggage`. `noFlight`이면 허용량 `null`, 아니면 둘 다 필수(0~100,000g). 가방 무게는 없으면 0(0~100,000g). 값이 실제로 바뀌면 내 확정을 푼다 | 400 `INVALID_INPUT` | 자기 것만 | S18, S19, NT23, NT56, NT57 |
| `GET /trips/{t}/me/items` (덧붙임) | 본인 | `baggage \| null`, `bag { cabinTotalG, checkedTotalG, cabinOverG, checkedOverG }`, `confirmedAt`, 짐마다 `carriage { CABIN, CHECKED, ON_BODY }`(판정·기준일·출처), `warningVersion`, `confirmBlockers`, `confirmWarnings`, `betaCohort \| null` | | | S10, S19, NT20~22, NT24, NT26~29 |
| `POST /trips/{t}/me/confirmation` | 본인 | → 200 `{ confirmedAt }`. 경고가 있으면 `{ warningVersion }`을 보낸다. 차단과 경고를 다시 검사하고 유효한 확정은 시각을 유지한다 | 409 `CONFIRMATION_BLOCKED`(+`latest`: 막는 것 또는 재확인할 경고 `ConfirmIssue[]`) | | S19, NT21, NT27, NT57 |
| `DELETE /trips/{t}/me/confirmation` | 본인 | → 204 | | | S19 |
| `GET /trips/{t}/me/carriage-preview?name=&quantity=&excludeItemId=` | 멤버 | → `{ catalogMatched, estimatedWeightG, restricted, carriage { CABIN, CHECKED, ON_BODY }, defaultLocation }`. `defaultLocation`은 위치를 보내지 않고 내 개인·필수 짐으로 저장하면 들어가는 위치이고 위험 품목이면 null이다. 개수 제한은 내 다른 짐과 합친다. 고치는 중인 짐은 `excludeItemId`로 뺀다 | 400 `INVALID_INPUT`(이름이 없거나 짐 이름 규칙에 맞지 않을 때, 수량이 숫자가 아닐 때) | | S10, S19 |
| `POST /trips/{t}/item-validations` | 멤버 | `{ rows: [{ clientRowId, name, catalogItemId?, quantity, excludeItemId?, location?, conditions? }] }`(1~20줄) → 200 `{ rows: [{ clientRowId, savable, carriage, findings, allowedLocations, conditionFields, requiredFields, ruleVersion, defaultLocation }] }`. `defaultLocation`은 `carriage-preview`와 같다. 처음 짐 고르기, 자주 챙기는 짐 다시 추가, 사진 확정은 위치가 없는 짐의 처음 위치로 쓴다. 부른 사람이 챙긴다고 보고 저장 전에 확인한다. 보낸 순서대로이고 아무것도 저장하지 않는다. 결과는 저장 권한이 아니며 저장할 때 다시 본다 | 400 `INVALID_INPUT`(줄 수, 이름 규칙, `clientRowId` 1~40자 밖이나 중복, 수량 1 미만, 조건 범위, 사전에 없는 `catalogItemId`), 401, 404 | 내 짐·허용량·규칙을 한 스냅샷에서 읽는다 | S25, NT29 |
| 홈 `members[]` (덧붙임) | 멤버 | `progress { checkedCount, totalCount }`, `hasUncheckedRequired`, `confirmed`, `bagRemainingPercent \| null` | | | S8, S18, S19 |
| 다른 멤버의 짐 (덧붙임) | 멤버 | `progress`, `confirmed`, `baggage { noFlight, cabinAllowanceG, checkedAllowanceG }` | | | PRD 7-3, S18 |

- **판정:** `ALLOWED` / `LIMITED` / `FORBIDDEN`(규칙), `NEEDS_REVIEW`(확인 필요), `NOT_REQUIRED`(검사 불필요). 항공편 없음이면 `carriage`는 `null`. 개수 제한이 있는 규칙은 같은 품목 수량 합계가 그 개수를 넘으면 `FORBIDDEN`, 넘지 않으면 `LIMITED`.
- **위치별 사유 (AI·R):** 위치별 판정에 필수 배열 `reasons`를 보낸다. 사유마다 `{ code, note, sourceUrl, effectiveDate, totalQuantity, maxQuantity }`이고 겹친 사유를 모두 준다. 사유가 없으면 빈 배열이다. `LIMITED`의 조건은 기존 `note`에 있다.
  - `FORBIDDEN`: `PROHIBITED`(수량·조건과 관계없이 세 위치 모두 금지), `INVALID_LOCATION`(이 위치에서 금지. 두 위치가 함께 금지일 수 있다), `CONDITION_NOT_MET`(입력한 조건이 이 위치의 기준을 벗어남. S25), `QUANTITY_EXCEEDED`(수량 초과. 한도가 있는 규칙의 문구와 출처를 쓰고, `totalQuantity`·`maxQuantity`는 이 사유에만 있다. 합산 범위는 규칙이 정하고, 개수는 위치와 관계없이 같은 품목을 합친다. 손소독제·스프레이의 용량 합계가 넘으면 두 값은 `null`이고 `totalMl`·`maxMl`이 있다. 금지된 위치도 그 범위에 들면 함께 적는다)
  - `NEEDS_REVIEW`: `CONDITION_REQUIRED`(필요한 정보 없음), `UNMATCHED`(사전에 없는 이름), `UNREVIEWED`(노선 검토 기록이 없거나 미검토, 적용할 위치 규칙 누락), `OUT_OF_SCOPE`(범위 미상·항공사 전용·수동 확인 필요, 100Wh 초과 160Wh 이하 배터리의 항공사 승인), `REVIEW_OVERDUE`(한국 날짜 기준 재검토일 다음 날부터). 금지와 겹치면 `result`는 `FORBIDDEN`이고 사유는 함께 준다.
  - `NOT_REQUIRED`는 해당 노선에 적용 규칙이 없고 기한이 유효한 `EXEMPT`일 때만 준다.
  - 걸린 사유가 없으면 빈 배열이다. `LIMITED`의 조건은 `note`에 있다
  - 판정의 `note`·`sourceUrl`·`effectiveDate`는 첫 번째 사유의 근거다. 사유가 없으면 그 위치 규칙의 근거다
  - `LIMITED`는 조건부 허용이다. 입력 조건을 모두 충족해도 반입 시 지킬 사항은 `note`로 안내한다. 입력으로 확인하는 조건(배터리 용량, 가위·공구 길이, 용기 용량)은 정보가 없으면 `CONDITION_REQUIRED`다
- **막는 것:** `BAGGAGE_MISSING`, `WEIGHT_MISSING`(기내·위탁 짐, 미탑승 제외), `LOCATION_REQUIRED`(위치 미정, 미탑승 제외), 금지·위치 오류·수량 초과(CARRIAGE_FORBIDDEN), 필수 조건 누락·미충족(CARRIAGE_LIMITED).
- **경고(확인할 짐 시트):** 차단 조건이 없는 `CARRIAGE_LIMITED`, `CARRIAGE_NEEDS_REVIEW`, `OVERWEIGHT`. 현재 위치에서 입력 조건을 검사해 모두 충족한 `LIMITED`는 판정과 안내를 유지하고 `confirmWarnings`에서 제외한다. `OVERWEIGHT`는 기내·위탁이 둘 다 넘어도 하나다.
- **계산:** 기내 = 기내 짐 + (위탁 허용량이 0이면 가방 무게), 위탁 = 위탁 짐 + 가방 무게. 몸에 지닌 짐과 무게 없는 짐은 뺀다. 개수 제한은 분류와 관계없이 내 짐의 같은 품목(별칭 포함) 수량을 합친다. 가방 남은 정도는 S18 식대로, 계산할 수 없으면 `null`.
- **보는 사람에 따라 빠지는 것:** 반입 판정, 경고, 무게 합계, 초과 무게, 가방 무게는 본인 응답에만 있다. 다른 멤버에게는 허용량과 `bagRemainingPercent`만.

### 담당·구매

| 메서드·경로 | 누가 | 요청 → 응답 | 오류 | 동시성 | 근거 |
|---|---|---|---|---|---|
| `POST /trips/{t}/items/{id}/assignee` | 누구나 | `{ assigneeMemberId \| null, version }` → 200 `Item`. `null`은 미정. 담당자가 바뀌면 `checked = false`, 위치는 새 담당자의 기본값. 옛 담당자와 새 담당자의 확정을 다시 검사한다. 같은 사람이면 그대로 200 | 400 `INVALID_INPUT`, 409 `SHARED_ITEM_ASSIGNEE_CONFLICT`(+`latest`) | `item.version`. 부른 사람, 지금 담당자, 새 담당자의 멤버 행을 짐 행보다 먼저 `FOR NO KEY UPDATE`로 잠근다. 기다리는 동안 부른 사람이 나갔으면 404(#484) | S6, S19, NT24 |
| `POST /trips/{t}/items/{id}/check` (공용 짐) | 담당자, 미정이면 누구나 | `{ checked, version }` → 200 `Item`. 미정인 짐을 체크하면 체크한 사람이 담당자가 된다 | 403 `FORBIDDEN`, 409 `SHARED_ITEM_ASSIGNEE_CONFLICT`(+`latest`) | `item.version`. 기다리는 동안 부른 사람이 나갔으면 404 `TRIP_NOT_FOUND`(#484) | S6, log 12/03 |
| `PATCH …/items/{id}` `{ needsPurchase }` | 누구나 | 짐 PATCH 그대로 | 409 `PURCHASE_EXPENSE_EXISTS` | `item.version` | S21 |
| `DELETE …/items/{id}` (구매 지출 있음) | 그 지출의 등록자, 방장 | → 204. 같은 트랜잭션에서 지출부터 지운다 | 403 `FORBIDDEN` | | S21 |
| `POST /trips/{t}/expenses` + `itemId`, `itemVersion` | 누구나 | 짐이 공용 짐이고 구매 지출이 아직 없어야 한다. 짐 행의 `version`을 확인하며 `needsPurchase`를 함께 켠다 | 400 `INVALID_INPUT`, 409 `PURCHASE_EXPENSE_EXISTS` · `ITEM_VERSION_CONFLICT`(+`latest`: 짐) | `expense.item_id` UNIQUE, 멱등키, `item.version` | S21, NT64 |
| 홈 (덧붙임) | 멤버 | `sharedItems: Item[]`(짐마다 `purchaseExpense { expenseId, payerName, payerLeft, payerWithdrawn, amountWon, canDelete } \| null`), `sharedProgress { checkedCount, totalCount }`. 공용 짐 수정 화면도 이 값으로 그린다 | | | S3, S6, S21 |

- **보는 사람에 따라 달라지는 것:** `canDelete`는 보는 사람이 그 지출의 등록자나 방장일 때만 `true`.
- **충돌 message:** 담당자가 있으면 "담당자가 {이름}(으)로 먼저 정해졌어요."(서버가 조사를 맞춘다), 비었거나 담당자가 부른 사람 자신이면 "다른 멤버가 먼저 바꿨어요."
- 구매 지출을 지우면 `needsPurchase`는 `true`로 남는다(S21).

### 경비·정산

| 메서드·경로 | 누가 | 요청 → 응답 | 오류 | 동시성 | 근거 |
|---|---|---|---|---|---|
| `GET /trips/{t}/expenses` | 멤버 | → `items: [{ id, title, amountWon, payerMemberId, shareCount, itemId, registeredByMemberId }]`(최근 것부터), `tripAmountWon`, `settlement { members: [{ memberId, paidWon, owedWon, balanceWon }], transfers: [{ fromMemberId, toMemberId, amountWon }] } \| null` | 404 | | S11, S13 |
| `POST /trips/{t}/expenses` | 멤버 | 헤더 `Idempotency-Key: <uuid>`, `{ title, amountWon, payerMemberId, shareMemberIds, itemId?, itemVersion? }` → 201 `Expense`. 같은 키면 입력을 다시 검사하지 않고 처음 만든 지출을 200으로(그 사이 결제자·나눌 사람이 나갔거나 짐이 바뀌어도) | 400 `INVALID_INPUT`, `itemId` 오류(담당·구매) | 멱등키 UNIQUE. `trip` 행을 `FOR KEY SHARE`로 먼저 잠가 필수 짐 추가와 교착하지 않는다. 이어서 부른 사람과 결제자·나눌 사람 중 나가지 않은 멤버 행을 짐 행보다 먼저 `FOR SHARE`로 잠근다(나가기는 지출이 커밋된 뒤에 나간다). 기다리는 동안 부른 사람이 나갔으면 만들지 않고 404(#473). 이미 처리한 키는 그때도 처음 지출을 돌려준다 | S11, S21, NT96, NT97 |
| `GET /trips/{t}/expenses/{id}` | 멤버 | → `Expense { id, title, amountWon, payerMemberId, shareMemberIds, itemId, itemName, registeredByMemberId, canEdit, version }` | 404 `EXPENSE_NOT_FOUND` | | S12 |
| `PATCH /trips/{t}/expenses/{id}` | 등록자, 방장 | `{ version, title?, amountWon?, payerMemberId?, shareMemberIds? }` → 200 `Expense`. `itemId`는 바꾸지 않는다 | 400 `INVALID_INPUT`, 403 `FORBIDDEN`, 409 `EXPENSE_VERSION_CONFLICT`(+`latest`) | `expense.version`. 부른 사람과 보낸 결제자·나눌 사람 중 나가지 않은 멤버 행을 지출 행보다 먼저 `FOR SHARE`로 잠근다. 기다리는 동안 부른 사람이 나갔으면 404(#473) | S12, NT95 |
| `DELETE /trips/{t}/expenses/{id}` | 등록자, 방장 | → 204. 구매 지출이면 짐은 '새로 사야 해요'로 남는다 | 403 `FORBIDDEN` | 부른 사람의 멤버 행을 지출 행보다 먼저 `FOR SHARE`로 잠근다. 기다리는 동안 나갔으면 404(#473) | S12, S21 |
| 홈 (덧붙임) | 멤버 | `tripAmountWon` | | | S3, S11 |

- **보는 사람에 따라 달라지는 것:** `canEdit`는 등록자와 방장만 `true`. 지출과 정산은 모든 멤버에게 보인다.
- **입력 규칙:** 항목은 앞뒤 공백을 지운 1~20자, 금액은 1원~1억 원 정수. 결제자와 나눌 사람은 나가지 않은 멤버, 나눌 사람은 1명 이상. 고칠 때는 그 지출에 원래 있던 결제자와 나눌 사람이 나갔어도 그 역할 그대로 남길 수 있다(S22). 이 검사는 지금 version의 값에 기대므로 version이 오래됐으면 400보다 409가 먼저다.
- **계산:** 1인당 금액은 저장하지 않는다. 몫은 나눌 사람이, 남는 원은 결제자가 낸다(결제자가 나눌 사람에 없어도). 'N명, 1명당 N원' 문구는 프론트가 같은 식으로 계산하고, 정산과 차액 합계 0 검증은 서버가 한다. 합계가 0이 아니면 `settlement = null`로 주고 오류를 기록한다. 송금은 받을 돈이 가장 큰 사람과 보낼 돈이 가장 큰 사람을 짝지어 만든다(인원 − 1번 이하).

### 방과 멤버 (S22·S4, 12/18 이후)

화면은 [메뉴와 하위 화면](../design/figma-map.md#메뉴와-하위-화면-417)(log 12/22), 멤버별 시트는 [여행방 관리](../design/figma-map.md#여행방-관리-s22s4-1219)(log 12/19).

| 메서드·경로 | 누가 | 요청 → 응답 | 오류 | 동시성 | 근거 |
|---|---|---|---|---|---|
| `POST /trips/{t}/me/leave` | 멤버 | `{ nextHostMemberId \| null }` → 204. `left_at`을 적고 맡은 공용 짐을 미정으로. 방장이면 `nextHostMemberId`가 방장이 되고 null이면 남은 멤버 중 무작위. 방장이 아니면 무시. 마지막 멤버면 `closed_at`을 적는다 | 400 `INVALID_INPUT`(`nextHostMemberId`가 나가지 않은 다른 멤버가 아님), 404 | `trip` → `member` → `item` 순서로 잠근다. 공용 짐을 쓰는 쪽은 부른 사람과 새 담당 멤버 행을 짐 행보다 먼저 `FOR SHARE`로 잠근다(#484). 지출 등록·수정·삭제는 부른 사람과 넣을 멤버 행을 짐·지출 행보다 먼저 `FOR SHARE`로 잠근다(등록은 그 앞에 `trip` 행을 `FOR KEY SHARE`로) | S22 |
| `PUT /trips/{t}` | 방장 | `{ tripName?, destination, route, startDate, endDate, coverId? }` 또는 그림만 수정할 때 `{ coverId }` → 204. 여행명 생략 시 유지한다. 짐 목록은 그대로. `route`가 바뀌면 모두의 확정을 푼다. 목적지·`route`·출발 월이 바뀌면 방에 남긴 여행지 추천을 지운다 | 400 `INVALID_INPUT`(만들 때와 같은 규칙. 이미 지난 출발일은 그대로 둘 때만 받는다), 403 `FORBIDDEN`, 404 | `trip` 행을 잠근 뒤 멤버 행 | S1, S19, NT55 |
| `PUT /trips/{t}/host` | 방장 | `{ memberId }` → 204. 보낸 사람은 일반 멤버 | 400 `INVALID_INPUT`(자기 자신, 나가지 않은 멤버가 아님), 403 `FORBIDDEN`, 404 | `trip` 행을 잠근다 | S22 |
| `PATCH /trips/{t}/members/{memberId}` | 본인, 방장 | `{ name }` → 200 `{ memberId, name }` | 400, 403 `FORBIDDEN`, 404 `NOT_FOUND`(그 방의 나가지 않은 멤버가 아님), 409 `MEMBER_NAME_DUPLICATE` | 이름 UNIQUE(`left_at IS NULL`) | S4 |
| `DELETE /trips/{t}/members/{memberId}` | 방장 | → 204. 나가기와 같은 규칙으로 `left_at`, 공용 짐 미정. 초대 토큰을 새로 만든다 | 400 `INVALID_INPUT`(자기 자신), 403 `FORBIDDEN`, 404 `NOT_FOUND` | `trip` 행을 잠근다. 나가기와 같이 그 멤버를 넣는 지출 등록·수정이나 그 멤버가 부른 지출 등록·수정·삭제가 진행 중이면 커밋을 기다린다 | S4, NT95·NT96 |
| 경비 (덧붙임) | 멤버 | `GET /trips/{t}/expenses`에 `members: [{ memberId, name, left, withdrawn }]`(나간 멤버와 탈퇴한 멤버 포함). 경비 화면은 이 목록으로 이름을 찾는다 | | | S22, log 12/19 |
| 공용 짐 (덧붙임) | 멤버 | `purchaseExpense.payerLeft`, `payerWithdrawn` | | | S22 |

- **나간 사람:** 나가거나 내보내진 사람의 다음 요청은 멤버가 아니므로 404 `TRIP_NOT_FOUND`다. 다시 참여하면 `UNIQUE (trip_id, user_id)` 행을 다시 쓴다(data-model).
- **'새 방장' 배지:** API에 없다. 프론트가 방마다 마지막으로 본 방장을 브라우저에 기억해 바뀐 방장을 처음 볼 때 한 번 보인다(log 12/19).

### 회원 탈퇴 (#417)

모두 구현했다. 화면(#472)은 2026-12-23에 공개했다. 지우는 범위와 잠금 순서는 [탈퇴 정책](withdrawal.md)을 따른다.

| 메서드·경로 | 누가 | 요청 → 응답 | 오류 | 동시성 | 근거 |
|---|---|---|---|---|---|
| `DELETE /me` | 로그인 | 본문 없음 → 204. 카카오 연결을 끊은 뒤 한 트랜잭션에서 모든 방에 나가기 규칙을 적용하고 개인 기록, 계정, 모든 세션을 지운다 | 401, 403 `FORBIDDEN`(CSRF), 카카오나 DB 처리가 실패하면 500 `INTERNAL_ERROR`과 '탈퇴하지 못했어요. 잠시 뒤 다시 시도해 주세요.'이고 바뀐 것이 없다 | `app_user` → `trip`(id 순서) → 내 개인 짐 → `member` → 공용 짐 순서로 잠근다. 두 번 보내면 늦은 쪽도 204. 계정이 이미 없으면 카카오를 부르지 않고 204. 겹친 로그인은 기다렸다가 새 계정을 만든다 | #470, NT111~NT120 |
| `GET /me/trips` (덧붙임) | 로그인 | 여행마다 `isHost` | | | #469 |
| 경비 `members`, `purchaseExpense` (덧붙임) | 멤버 | `withdrawn`, `payerWithdrawn`. '탈퇴한 멤버 1' 같은 이름은 서버가 만들어 보낸다. 탈퇴한 멤버는 `left`·`payerLeft`도 true이고, 화면은 '나감'을 달지 않는다 | | | #469, NT114 |
| `POST /trips`, `POST /invites/{token}/join`, `POST /feedback`, `GET /me` (덧붙임) | 로그인 | 세션은 있는데 계정이 없으면 401 | 401 `UNAUTHENTICATED` | | #467 |

### 처음 짐 고르기 (AI·T, 12/18 이후)

화면은 [AI 짐 추천·분배](../design/figma-map.md#ai-짐-추천분배-1220-기획)(log 12/21), 설계는 [AI 짐 추천 설계](ai-packing.md#7-여행지-맞춤-초기-짐-추천) 7장. `POST /packing-suggestions`는 T09, `POST /trips`의 `initialItems`는 T10, 참여의 개인 짐 변경과 `…/me/initial-items`는 T11에서 구현했다.

| 메서드·경로 | 누가 | 요청 → 응답 | 오류 | 동시성 | 근거 |
|---|---|---|---|---|---|
| `POST /packing-suggestions` | 로그인 | `{ destination, route, startDate, endDate, retry }` → 200 `{ status, items }`. `items`는 공용·필수 짐의 `{ catalogItemId, name, category, quantity, recommended, carriageCaution }`이고 분류별로 기본 짐, 추천 짐 순서. `status`가 `READY`가 아니면 기본 짐만. AI에는 목적지·노선·출발 월만 보내고 결과는 목적지 키·출발 월로 저장해 다시 쓴다 | 400 `INVALID_INPUT`(만들기와 같은 입력 규칙), 401 | 같은 키 동시 요청에도 저장은 한 행 | S5, NT98~NT100 |
| `POST /trips` (덧붙임) | 로그인 | `initialItems: { catalogItemIds }`가 있으면 그 공용·필수 짐만 만들고 방장의 개인 짐은 만들지 않는다(방장도 처음 개인 짐을 고른다). 서버는 같은 목적지·노선·출발 월의 제안을 저장된 결과로 다시 만들어 보낸 품목이 그 안에 있는지 보고, 그 방의 추천 상태(`READY`·`NONE`·`SKIPPED`·`OFF`)를 남긴다. 저장된 결과가 없으면 `SKIPPED`(기본 짐만). 없으면 지금처럼 기본 목록 전부 | 400 `INVALID_INPUT`(제안에 없는 품목) | | S5, NT98, NT104 |
| `POST /invites/{token}/join` (바뀜) | 로그인 | 필수 짐 값 행만 만들고 개인 짐은 만들지 않는다. 개인 짐은 아래에서 고른다 | | | S5, NT101 |
| `GET /trips/{t}/me/initial-items` | 멤버 | → `{ pending, items, candidates }`. `pending`이면 고를 개인 짐을 추천 짐, 기본 짐 순서로. 방의 추천 상태가 `READY`가 아니면 기본 짐만. AI를 다시 부르지 않는다. `candidates`는 자주 챙기는 짐까지 더한 목록이다(아래) | 404 | | S5, S28, NT101~NT103 |
| `GET /trips/{t}/me/favorite-candidates` | 멤버 | 종료 제안 여부, 직접 저장 가능 여부와 내 후보 목록. manual=true면 직접 저장용 | 401, 404 | 조회로 완료하지 않는다 | S29 |
| `POST /trips/{t}/me/favorite-review` | 멤버 | SAVE·SKIP은 종료 제안 완료, MANUAL은 제외 해제와 직접 저장 → 204 | 400(대상·버전 오류), 401, 404 | 계정 → 방 → 멤버 순서로 잠근다. 자동 제안 재처리는 204 | S29 |
| `GET /trips/{t}/me/item-recommendations` | 멤버 | 아직 알리지 않은 본인 후보만 조회 | 401, 404 | 읽기 스냅샷 | S27 |
| `POST /trips/{t}/me/item-recommendations` | 멤버 | 빈 rows로 노출을 확보하고 후보별 선택을 보낸다. 저장·제외 시 같은 묶음에서 생략한 후보는 보류한다 | 400 (유효하지 않거나 변경된 후보), 401, 404 | 계정 잠금 후 멤버 확인 | S27 |
| `POST /trips/{t}/me/initial-items` | 멤버 | `{ catalogItemIds, manuallySelectedCatalogItemIds?, favorites? }` → 204. `favorites`를 보내면 200 `{ rows }`(`items/batch`와 같은 행별 결과). 고른 짐만 개인 짐(비공개·체크 안 됨)으로 만들고 `member.initial_items_chosen_at`을 적는다. 이미 골랐으면 아무것도 바꾸지 않고 204 | 400 `INVALID_INPUT`(고를 짐에 없는 품목), 404 | `trip` → `member` 순서로 잠가(나가기와 같은 순서) 두 번 보내도 한 번만 만든다. `favorites`가 있으면 계정을 먼저 잠근다 | S5, S17, S28, NT101 |

- **화면 흐름:** 새 여행방 '다음' → `POST /packing-suggestions`(로그인이 없으면 먼저 카카오 로그인) → `FAILED`면 '다시 불러오기'가 `retry: true`로 다시 부르고, 다시 `FAILED`면 기본 짐으로만 진행 → '선택한 짐으로 설정'이 `POST /trips` → 홈에서 `GET …/me/initial-items`의 `pending`이면 시트. 시트를 닫으면 API를 부르지 않고, 내 짐에 들어올 때 다시 `pending`을 본다.
- **`candidates` (S28):** `{ source, favoriteId, catalogItemId, name, quantity, location, carriageCaution, alreadyAdded, selected }`. 자주 챙기는 짐 → 여행지 추천 → 기본 짐 순서이고 같은 품목은 앞선 출처만 남긴다. 저장한 짐은 여행 수가 많은 것, 최근에 등록한 것, 이름 순서다. 여행 수는 지금 멤버인 열린 실제 방에서 세고 저장 목록으로 추가한 것도 넣는다(반복 추천의 여행 수에는 넣지 않는다). `alreadyAdded`는 이 여행의 내 개인 짐에 같은 짐이 있는지다. `selected`는 저장한 짐과 기본 짐이 true, 여행지 추천과 이미 등록한 짐이 false다. 고른 뒤에는 저장한 짐만 준다. 처음 6개와 전체보기는 화면이 나눈다.
- **저장한 짐을 함께 고르기 (S28):** `favorites`의 일부를 만들지 못해도 나머지를 만들고 고르기를 마친다. `REJECTED`·`FAILED` 행은 `items/batch`로 다시 보낸다. 이미 골랐으면 처음 만든 행은 그 결과를, 나머지는 만들지 않고 `SKIPPED`를 준다. `SKIPPED`는 다른 기기에서 먼저 골랐을 수 있어 바로 다시 보내지 않고, `candidates`를 다시 읽어 `alreadyAdded`를 보고 고르게 한다.
- **기존 데이터:** 이 기능 전에 참여한 멤버는 개인 짐이 이미 있으므로 마이그레이션에서 `initial_items_chosen_at`을 참여 시각으로 채운다(`pending` false). 나갔다 다시 참여한 멤버는 고른 기록을 그대로 쓴다.
- **추천 이유:** 화면에 보이지 않아(log 12/21) 응답에 넣지 않는다.

### 이름 매칭 (AI·N, 12/18 이후)

설계는 [AI 짐 추천 설계](ai-packing.md#5-낯선-이름을-품목에-맞추는-흐름) 5장. N02에서 구현한다.

| 메서드·경로 | 누가 | 요청 → 응답 | 오류 | 동시성 | 근거 |
|---|---|---|---|---|---|
| `POST /trips/{t}/catalog-suggestions` | 멤버 | `{ name, externalProcessing }` → 200 `{ status, candidates, keepsDetail, unavailableReason? }`. 별칭을 다시 찾아 있으면 `MATCHED`와 그 품목. 없으면 숫자열(4자리 이상)·이메일을 지운 이름으로 저장된 결과를 찾고, 없을 때만 모델에 이름과 `번호. 표준명` 목록을 보낸다(6초, 재시도 없음). 목록 밖·중복 번호와 넷째부터는 버린다. 후보가 있으면 `READY`, 없으면 `NONE`, 지운 뒤 비면 모델 없이 `NONE`. 시간 초과·외부 오류·횟수 초과는 `FAILED`, 꺼져 있으면 `OFF`(후보 빈 배열). `keepsDetail`은 입력에 숫자가 있으면 true | 400 `INVALID_INPUT`(`externalProcessing`이 false, 이름 1~20자 밖), 401, 404 | 같은 이름 동시 요청에도 저장은 한 행 | S10, NT105~NT108 |

- **고른 품목의 저장:** 후보를 고르고 이름은 그대로 저장하면 짐 추가·수정에 `catalogItemId`를 함께 보낸다. 서버는 그 품목으로 반입 판정을 하고, 그 필드가 붙은 추가와, 그 필드로 품목이 바뀐 수정을 세어 선택률(÷ `READY` 응답 수)을 본다. 같은 품목을 다시 보낸 수정은 세지 않는다(log 12/22).
- **고른 품목으로 저장한 짐:** `Item`에 `catalogItem { catalogItemId, name } | null`(짐의 품목과 표준명)이 있다. 이름과 맞춘 품목이든 고른 품목이든 같다. 짐 수정 화면은 표준명이 짐 이름과 다르고 이름만으로는 품목을 찾지 못하면(별칭으로 찾는 이름은 제외) 그 품목을 고른 상태로 열어 표준명으로 반입을 미리 본다. 바꾸지 않은 품목은 저장에 다시 보내지 않는다(log 12/22). 이름은 두고 [바꾸기] → '잘 모르겠어요'로 그 품목을 잊었으면 `null`을 보낸다(#712).
- **쓸 수 없는 이유 (#515):** `unavailableReason`은 `OFF`·`FAILED`에만 있다. `OFF`는 `DECLINED`(허용하지 않음)·`DISABLED`(꺼 둠)·`BUDGET`(월 한도), `FAILED`는 `DAILY_LIMIT`(계정당 하루 30회)·`TIMEOUT`·`ERROR`(그 밖의 외부 오류, 분당 횟수)다. `status`의 뜻은 그대로다. S24 `item-analyses`의 `unavailableReason`도 같은 값을 쓴다.
- **결과가 없을 때의 화면:** 짐은 '확인 필요'로 저장한다. `NONE`은 '비슷한 품목을 찾지 못했어요', `FAILED`는 '분석하지 못했어요'와 [다시 시도]다. 그중 `DAILY_LIMIT`은 한도 시트도 연다. `OFF`면 버튼을 숨기되 `DECLINED`면 전송 안내를 다시 연다. 저장·확정은 막지 않는다.
- **다시 쓰기와 횟수:** `READY`만 `catalog_suggestion`에 저장한다. `NONE`은 저장하지 않아 다시 찾으면 모델을 다시 부르고 횟수에 넣는다. 저장된 결과로 답하면 모델을 부르지 않고 횟수에도 넣지 않는다. 횟수는 계정당 분당 5회이고 `POST /packing-suggestions`와 따로 센다.
- **로그:** 이름·응답 본문·키는 남기지 않고 상태, 지연, 토큰 수만 남긴다.

### 품목 사전 검색 (S24)

| 메서드·경로 | 누가 | 요청 → 응답 | 오류 | 동시성 | 근거 |
|---|---|---|---|---|---|
| `GET /catalog/items?q=` | 로그인(여행 참여와 관계없음) | → `{ items: [{ catalogItemId, name, unitWeightG, matchedAlias }] }`. 정규화한 표준명·별칭에 `q`가 들어 있는 품목을 최대 10개. 없으면 빈 배열 | 400 `INVALID_INPUT`(`q`가 없거나 앞뒤 공백을 지운 1~20자 밖이거나 NUL 문자가 있음), 401 | | S24 |

- **순서:** 정확히 같음 → 앞부분이 같음 → 들어 있음. 같은 단계는 표준명 가나다순이고, 품목의 단계는 표준명과 별칭 중 가장 앞선 것이다.
- **`matchedAlias`:** 별칭이 표준명보다 앞선 단계로 맞을 때 그 별칭(여럿이면 가나다순 첫 번째), 아니면 `null`. `catalog_alias`에 저장된 모양(공백 없이, 영문 소문자)이다.
- 외부 AI를 부르지 않고 `q`를 로그에 남기지 않는다. 고를 후보만 주며, 짐 이름을 품목과 맞추는 규칙과 반입 판정은 바꾸지 않는다.

### 자주 챙기는 짐 (S28)

화면은 #452다. 처음 짐 고르기에 저장한 짐을 더하는 계약은 [위](#처음-짐-고르기-ait-1218-이후)에 있다.

| 메서드·경로 | 누가 | 요청 → 응답 | 오류 | 동시성 | 근거 |
|---|---|---|---|---|---|
| `GET /me/favorite-items` | 로그인(여행 참여와 관계없음) | → `{ items: FavoriteItem[] }`. 최근에 저장한 것부터 | 401 | | S28, F-02-08 |
| `POST /me/favorite-items` | 로그인 | `{ rows: [{ clientRowId, name, quantity?, weightG?, location?, catalogItemId?, conditions? }] }`(1~50건) → 200 `{ rows: [{ clientRowId, result, item }] }`. 보낸 순서대로 `CREATED`나 `ALREADY_SAVED` | 400 `INVALID_INPUT`(한 행이라도 틀리면 모두 저장하지 않음, `clientRowId` 겹침), 401, 403 | 계정 행을 잠그고 `(user_id, identity_key)` UNIQUE. 두 기기에서 동시에 저장해도 한 행만 남고 늦은 쪽은 `ALREADY_SAVED` | AC-2-11, EX-2-02, EX-2-09 |
| `PATCH /me/favorite-items/{id}` | 본인 | `{ version, name?, quantity?, weightG?, location?, catalogItemId?, conditions? }` → 200 `FavoriteItem`. `location`은 `null`이면 비운다 | 404 `ITEM_NOT_FOUND`, 409 `ITEM_VERSION_CONFLICT`(+`latest`), 400 `INVALID_INPUT`, 401, 403 | `favorite_item.version`. 바뀐 값이 없으면 200이고 그대로다 | AC-2-11 |
| `DELETE /me/favorite-items/{id}` | 본인 | → 204. 추천 제외 목록에 넣는다. 여행방의 짐은 그대로다 | 404 `ITEM_NOT_FOUND`, 401, 403 | 계정 행을 잠그고 지우기와 제외를 함께 한다 | AC-2-11, AC-2-12, F-02-08 |
| `GET /me/recommendation-exclusions` | 로그인 | → `{ items: [{ id, name }] }`. 최근에 뺀 것부터. `name`은 뺄 때의 이름 | 401 | | AC-2-13 |
| `DELETE /me/recommendation-exclusions/{id}` | 본인 | → 204. `id`는 추천 제외의 ID다(짐이나 품목의 ID가 아니다) | 404 `ITEM_NOT_FOUND`, 401, 403 | 계정 행을 잠근다. 이미 푼 것은 404 | AC-2-13 |
| `POST /trips/{t}/items/batch` | 멤버 | 필수 헤더 `Idempotency-Key`(UUID) + `{ rows: [{ clientRowId, favoriteId, quantity?, location?, conditions? }] }`(1~50건) → 200 `{ rows: [{ clientRowId, result, itemId, code, findings }] }`. 저장한 값에 고친 값을 얹어 내 개인 짐(비공개·체크 안 됨)으로 만든다 | 400 `INVALID_INPUT`(`clientRowId` 겹침, 키 없음), 401, 403, 404 `TRIP_NOT_FOUND`, 409 `IDEMPOTENCY_KEY_REUSED`(만든 행을 다른 내용으로 다시 보냄, 아무것도 만들지 않음) | 계정 → 여행방 → 멤버 순서로 잠근다. 같은 키·같은 행은 한 번만 만든다. 기다리는 동안 나갔으면 404 | F-02-07, AC-2-09·10·12, EX-2-06·07·08 |

- **여행에 다시 추가:** `result`는 `CREATED`, `REJECTED`(`code`가 `ITEM_NOT_FOUND`면 저장 목록에 없음, `CARRIAGE_PROHIBITED`면 어디에도 실을 수 없음), `FAILED`(저장하지 못함)다. 위치가 맞지 않거나 수량을 넘거나 조건을 모르는 짐은 짐 추가처럼 만들고 `findings`로 알린다. 하나라도 만들면 내 확정을 푼다. 이미 등록한 짐이어도 따로 만들며 수량 제한은 모두 합쳐 본다. 만들지 못한 행은 같은 키로 고쳐 다시 보낼 수 있다. 등록 경로는 `FAVORITE`라 반복 추천의 여행 수에 넣지 않는다.
- **`FavoriteItem`:** `{ id, name, quantity, weightG, weightEstimated, location, catalogItem, conditions, version }`. 체크와 반입 판정은 담지 않는다.
- **추가 조건 저장:** 반복 추천과 지난 여행에서 저장하면 선택한 짐의 추가 조건도 복사한다. 수정에서 `conditions`를 보내면 통째로 바꾸고 `{}`면 비운다. 보내지 않거나 `null`이면 그대로 두되 다른 품목이 되면 비운다.
- **추가 조건 확인:** 처음 짐 고르기와 `items/batch`는 저장한 조건을 자동으로 복사하지 않는다. 화면은 `favoriteId`로 `GET /me/favorite-items`의 `id`를 찾아 저장한 조건을 보여 준다. 본인이 확인한 값을 `favorites[].conditions` 또는 `rows[].conditions`로 보내면 이 여행의 노선과 규칙으로 다시 검사한다.
- **같은 짐:** 품목이 같으면 이름이 달라도 같은 짐이다. 품목이 없으면 정규화한 이름으로 본다. 이미 있으면 저장된 값을 바꾸지 않으므로 같은 요청을 다시 보내도 된다.
- **남의 목록:** 남의 ID는 다른 오류보다 먼저 없는 ID와 같은 404다.
- **추천 제외:** 반복 추천과 여행 종료 추천에만 쓴다. 처음 짐 고르기의 여행지 추천과 기본 짐 후보에서는 빼지 않는다. '다시 추천하지 않기'를 고르거나 저장 목록에서 지우면 들어간다. 해제하거나 `POST /me/favorite-items`로 다시 저장하면(`ALREADY_SAVED`여도) 풀린다. `PATCH`로 이름이나 품목을 바꿔 제외된 짐과 같은 짐이 되어도 풀린다. 해제만 하면 저장 목록에는 들어가지 않고, 등록한 여행 수가 기준 이상이면 다시 추천한다. 반복 추천을 이미 보인 여행에서는 다시 보이지 않는다.
- **입력 규칙:** 이름·수량·무게는 짐과 같다. 위치를 보내지 않으면 정하지 않은 것(`null`)으로 둔다. 이름을 바꾸면 짐처럼 품목과 예상 무게를 다시 찾는다.

### 짐 자동 분석 (S24)

| 메서드·경로 | 누가 | 요청 → 응답 | 오류 | 동시성 | 근거 |
|---|---|---|---|---|---|
| `POST /trips/{t}/item-analyses` | 멤버 | `{ rows: [{ clientRowId, name, quantity, excludeItemId? }] }`(1~20줄) → 200 `{ rows: [{ clientRowId, status, catalogItem, cautionItem?, candidates, unitWeightG, weightSource, keepsDetail, availability, unavailableReason? }] }`. 보낸 순서대로다. 아무것도 저장하지 않는다 | 400 `INVALID_INPUT`(줄 수, 이름 1~20자 밖이나 NUL 문자, `clientRowId` 1~40자 밖이나 중복, 수량 1 미만), 401, 404 | 같은 계정이 분석 중인 이름을 다시 보내면 AI를 또 부르지 않고 결과를 함께 쓴다. 자기 제한 시간(6초·15초)을 넘으면 `FAILED`다. 이렇게 기다리는 요청은 계정마다 동시에 5개까지이고, 넘으면 기다리지 않고 바로 `FAILED`다 | S24 |

| `status` | 뜻 | AI 호출 |
|---|---|---|
| `MATCHED` | 사전·별칭과 정확히 같다. `catalogItem`이 있고 무게는 품목의 기본 무게(`CATALOG`) | 없음 |
| `READY` | 후보·주의 품목·예상 무게(`AI`) 중 하나 이상을 찾았다. AI가 빈 결과를 줘도 서버가 단독 배터리를 확인하면 여기에 해당한다 | 최근 결과가 없을 때만 |
| `NONE` | AI에서 쓸 수 있는 결과가 없다. 민감정보를 지운 뒤 빈 이름도 여기다 | 빈 이름은 없음 |
| `FAILED` | 시간 초과, 외부 오류, 틀린 답, 분당 5회 초과, 동시에 기다리는 요청 5개 초과. 잠시 뒤 다시 할 수 있다 | 횟수·대기 초과는 없음 |
| `LIMITED` | 오늘(KST) 30회를 다 썼다 | 없음 |
| `CONSENT_REQUIRED` | AI 전송 설정의 텍스트가 미선택이거나 거절이다. 분석하는 사이 거절해 보내지 않은 때도 같다 | 없음 |
| `OFF` | 서버에서 껐거나 월 한도에 닿았다 | 없음 |

- **직접 입력:** 어느 상태든 200이고 이름·무게를 직접 적어 저장할 수 있다. 상태는 줄마다 다르다.
- **횟수와 시간:** 사전과 최근 결과에 없는 이름만 모아 한 번 보내고 1회로 센다. 한 줄이면 6초, 두 줄부터 15초이며 다시 시도하지 않는다. `POST …/catalog-suggestions`와 하루 횟수는 함께, 분당 횟수는 따로 센다.
- **쓸 수 없는 이유:** `unavailableReason`은 `CONSENT_REQUIRED`면 `DECLINED`, `OFF`면 `DISABLED`·`BUDGET`, `LIMITED`면 `DAILY_LIMIT`, `FAILED`면 `TIMEOUT`·`ERROR`다. 그 밖의 상태에는 없다.
- **동시에 기다리는 수:** 기다리는 요청은 AI를 부르지 않아 분당 횟수에 들지 않지만 서버 스레드(기본 200개)를 최대 15초 잡는다. 그래서 AI를 부르는 분당 5회와 같은 5개로 막는다.
- **보내는 것:** 이메일과 4자리 이상 숫자열(전화·주민·카드 번호 등)을 지운 이름과 `번호. 표준명` 목록뿐이다. 단위가 붙은 수치는 남긴다. 0으로 시작하지 않는 붙여 쓴 4~5자리 뒤에(공백 허용) `mAh`·`Ah`·`Wh`·`W`·`ml`·`L`·`cc`·`mg`·`g`·`kg`·`mm`·`cm`가 올 때만이고, 앞의 숫자와 글자 없이 이어지면 지운다. `catalog-suggestions`는 지금처럼 4자리부터 모두 지운다. 이름과 답은 로그에 남기지 않는다.
- **답 검증:** 목록 밖·중복 품목과 넷째부터는 버린다. 무게는 1~100,000g만 쓴다. 번호가 없거나 겹친 줄만 `FAILED`다.
- **최근 결과:** 후보가 있는 결과만 계정별로 서버 메모리에 1시간 둔다. 품목 사전이 바뀌면 쓰지 않는다. DB에는 남기지 않는다. 만료된 것은 1분마다 지운다. 탈퇴하거나 텍스트 전송을 거절하면 바로 지우고, 그때 진행 중이던 분석도 저장하지 않는다. 거절한 뒤에는 최근 결과도 쓰지 않으며 다시 허용하면 새로 보낸다. 사진 선택을 바꿀 때는 지우지 않는다.
- **반입 판정:** `availability`는 서버 규칙으로만 정한다. 정확히 매칭되지 않아도 서버가 위험 품목으로 확인한 `cautionItem`(품목 번호·표준명·기본 무게)이 있으면 그 품목으로 검사한다. 단독 ‘배터리’는 AI 응답과 관계없이 보조배터리로 검사한다. 항공편이 없으면 주의 품목을 생략한다. 일반 후보만 있으면 고르기 전까지 세 위치 모두 `NEEDS_REVIEW`다. 개수는 내 짐과 요청의 다른 줄을 합치고 `excludeItemId`의 짐은 뺀다. 항공편 없음이면 `null`이다.

### 의견 (베타 W4, 12/18 이후)

| 메서드·경로 | 누가 | 요청 → 응답 | 오류 | 동시성 | 근거 |
|---|---|---|---|---|---|
| `POST /feedback` | 로그인 | 헤더 `Idempotency-Key` + `{ category, text, screen, version }` → 201 `{ id }`. `category`는 `BUG`·`INCONVENIENCE`·`SUGGESTION`·`PRAISE`, `text`는 앞뒤 공백을 지운 1~1000자, `screen` 1~100자·`version` 1~40자. 시트 전송 상태 `PENDING`으로 저장한다 | 400 `INVALID_INPUT`(분류·길이 밖, 멱등키 없음), 401 | 같은 사용자가 같은 키로 다시 보내면 입력을 다시 보지 않고 처음 의견을 200으로. 키는 사용자마다 따로다 | #341 |

- **로그:** 글은 남기지 않는다. 시트로 보내는 것은 #350이다.

## 자동 분배 (S20)

[요청과 응답 예시](ai-integrated-wbs.md#d01-버튼-자동-분배-계약)는 두 단계로 나뉜다. 여행방의 활성 멤버만 요청한다.

- `POST /trips/{t}/distribution/preview`로 미정 공용 짐을 계산한다. 계산 전 보류도 200으로 사유를 돌려준다. 최적안만 15분 안에 적용할 수 있다.
- `POST /trips/{t}/distribution/apply`에 `previewId`와 헤더 `Idempotency-Key`를 보낸다. 담당과 위치를 함께 저장하고 한 건이라도 실패하면 전체를 취소한다. 같은 사용자의 같은 방·키·요청은 24시간 동안 성공 결과를 재사용한다.
- 409와 410은 이전 안을 버리고 다시 계산한다. 다른 사람의 미리보기는 없는 것처럼 404로 응답한다.

## 필수 API 테스트

PRD '반드시 지킬 기준'과 conventions 8장의 머지 전 필수 테스트다. Testcontainers의 PostgreSQL로 돌리고, 시나리오는 [test-scenarios](../product/test-scenarios.md)가 원본이다.

| 기준 | 테스트 | NT |
|---|---|---|
| 담당자는 한 명 | 같은 짐에 서로 다른 담당자를 동시에 요청하면 하나만 성공, 나머지는 409와 최신 값(100회) | NT33 |
| | 미정인 짐을 두 명이 동시에 체크하면 한 명만 담당자 | NT76 |
| | 담당자 정하기와 미정인 짐 체크가 동시에 와도 담당자는 한 명 | NT77 |
| 비공개 정보 0건 | 표식 이름의 비공개 짐이 다른 멤버의 모든 응답(홈, 다른 멤버의 짐, 경비) JSON에 이름·수량·물품별 무게로 나오지 않음 | NT18 |
| | 방과 초대의 조회 API를 컨트롤러에서 모두 찾아 같은 검사를 함. 새 조회 API도 저절로 들어감(`PrivateItemSweepApiTest`) | NT18, #766 |
| | 다른 멤버의 짐 응답에 개인·공개·필수 짐의 `checked`가 없고, 필수 미체크 이름과 공용 짐 체크만 있음 | NT37 |
| | 남의 개인 짐에 PATCH·DELETE·check는 404이고 없는 ID일 때와 응답이 같음 | NT16, NT37 |
| | 다른 멤버 응답에 반입 판정, 무게 합계, 가방 무게가 없음 | NT78 |
| | 비로그인·비멤버의 `GET /trips/{t}`는 401·404, 미리보기는 개요와 `full`만, `/members`는 비로그인 401 | NT07, NT08 |
| 정산 차액 합계 0 | 2~6명, 지출 1~50건(결제자가 나눌 사람에 없는 경우 포함) 무작위 1,000회: 합계 0, 송금 인원 − 1 이하, 송금 후 잔액 0 | NT45 |
| | 차액을 일부러 어긋나게 하면 `settlement = null`과 오류 기록 | NT46 |
| | 100,000원 ÷ 3명은 결제자 33,334원, 제주 예시 4건 | NT44, S13 |
| 확인 안 된 품목을 '통과'로 표시하지 않음 | 규칙에 없는 짐과 용량에 따라 판정이 달라지는 품목은 `NEEDS_REVIEW` | NT26, NT28 |
| | `ALLOWED`·`LIMITED`·`FORBIDDEN` 판정에 출처와 기준일이 모두 있음 | NT79 |
| 지출 중복 등록 없음 | 같은 `Idempotency-Key`로 10번 동시 요청하면 지출 한 건, 모두 같은 ID | NT41 |
| | 다른 키로 같은 짐의 '샀어요'를 동시에 보내면 한 건 201, 나머지 409 `PURCHASE_EXPENSE_EXISTS` | NT49 |
| | '새로 사야 해요' 해제와 '샀어요'를 동시에 보내면 하나만 성공 | NT64 |
| 여행방 재전송은 한 번만 | 같은 `Idempotency-Key`로 10번 동시에 만들면 방 하나, 모두 같은 ID. 다른 사용자의 같은 키는 새 방 | #749 |
| 짐 재전송은 한 번만 | 같은 `Idempotency-Key`로 동시에 추가하면 짐 하나, 모두 같은 ID | S25 |
| | 자주 챙기는 짐 여러 줄(`items/batch`)을 같은 키로 동시에 보내면 한 벌만 만들고 모두 같은 결과. 저장한 짐을 담은 처음 짐 고르기도 같다 | S28 |

## 오류 코드

`code`는 프론트가 분기하는 것만 따로 둔다(conventions 5장). 그 밖의 입력 오류와 권한 없음은 `INVALID_INPUT`·`FORBIDDEN` 하나로 주고, `message`는 경우마다 구체적으로 쓴다.

| code | 상태 | message |
|---|---|---|
| `UNAUTHENTICATED` | 401 | 로그인이 필요해요. |
| `INVALID_INPUT` | 400 | 경우마다 다르다. 아래 표 |
| `FORBIDDEN` | 403 | 경우마다 다르다. 아래 표 |
| `TRIP_NOT_FOUND` | 404 | 여행방을 찾을 수 없어요. |
| `INVITE_NOT_FOUND` | 404 | 열 수 없는 초대 링크예요. 방장에게 새 링크를 요청하세요. |
| `ITEM_NOT_FOUND` | 404 | 짐을 찾을 수 없어요. |
| `EXPENSE_NOT_FOUND` | 404 | 지출을 찾을 수 없어요. |
| `MEMBER_NAME_DUPLICATE` | 409 | 이미 쓰고 있는 이름이에요. |
| `TRIP_FULL` | 409 | 인원이 가득 찼어요. |
| `ITEM_VERSION_CONFLICT` | 409 | 다른 멤버가 먼저 바꿨어요. / 다른 기기에서 먼저 바꿨어요. (자주 챙기는 짐) |
| `SHARED_ITEM_ASSIGNEE_CONFLICT` | 409 | 담당자가 {이름}(으)로 먼저 정해졌어요. / 다른 멤버가 먼저 바꿨어요. |
| `EXPENSE_VERSION_CONFLICT` | 409 | 다른 사람이 먼저 수정했어요. |
| `PURCHASE_EXPENSE_EXISTS` | 409 | 이미 구매 지출이 있어요. 지출을 지우면 바꿀 수 있어요. |
| `DISTRIBUTION_CONFLICT` | 409 | 분배할 짐이나 조건이 바뀌었어요. 다시 계산해 주세요. |
| `DISTRIBUTION_EXPIRED` | 410 | 분배안이 만료됐어요. 다시 계산해 주세요. |
| `RATE_LIMITED` | 429 | 계산 요청이 많아요. 1분 후 다시 시도해 주세요. |
| `CONFIRMATION_BLOCKED` | 409 | 확정하기 전에 고칠 짐이 있어요. |
| `CARRIAGE_PROHIBITED` | 409 | 비행기에 실을 수 없는 짐이에요. |
| `IDEMPOTENCY_KEY_REUSED` | 409 | 이미 처리한 요청이에요. 다시 시도해 주세요. |
| `NOT_FOUND` | 404·405 | 요청 주소를 다시 확인해 주세요. 없는 주소나 허용하지 않는 메서드 |
| `INTERNAL_ERROR` | 500 | 잠시 후 다시 시도해 주세요. / 탈퇴하지 못했어요. 잠시 뒤 다시 시도해 주세요. (`DELETE /me`) |

**`INVALID_INPUT` · `FORBIDDEN`의 message**

| 경우 | 상태 | message |
|---|---|---|
| 형식·필수 값 오류 | 400 | 입력한 내용을 다시 확인해 주세요. |
| 종료일이 출발일보다 앞섬 | 400 | 종료일은 출발일과 같거나 뒤여야 해요. |
| 지난 출발일 | 400 | 지난 날짜는 출발일로 고를 수 없어요. |
| 처음 짐 고르기에서 고를 수 없는 품목 | 400 | 고를 수 없는 짐이 있어요. 다시 불러와 주세요. |
| 이름 길이 | 400 | 이름은 1~10자로 써 주세요. |
| 개인 짐과 필수 짐 사이의 분류 변경 | 400 | 짐을 추가한 뒤에는 분류를 바꿀 수 없어요. |
| 공용 짐 분류 바꾸기 | 400 | 공용 짐은 분류를 바꿀 수 없어요. |
| 공용 짐 비공개 | 400 | 공용 짐은 늘 공개돼요. |
| 공용 짐이 아닌 짐에 담당·구매 | 400 | 공용 짐에서만 할 수 있어요. |
| 바꾼 이름이나 품목이 이미 저장한 다른 짐과 같음 | 400 | 이미 자주 챙기는 짐에 있어요. |
| 지출 금액 범위 | 400 | 금액은 1원부터 1억 원까지 넣을 수 있어요. |
| 담당자가 아닌 사람의 공용 짐 체크 | 403 | 가져가는 사람만 체크할 수 있어요. |
| 구매 지출이 있는 공용 짐 삭제 | 403 | 구매 지출을 등록한 사람과 방장만 지울 수 있어요. |
| 남의 지출 수정·삭제 | 403 | 등록한 사람과 방장만 고치거나 지울 수 있어요. |
| 다음 방장·넘길 멤버가 방에 없음 | 400 | 그 멤버는 이 방에 없어요. 다시 골라 주세요. |
| 자기 자신에게 방장 넘기기 | 400 | 다른 멤버를 골라 주세요. |
| 자기 자신 내보내기 | 400 | 나를 내보낼 수는 없어요. 방 나가기를 써 주세요. |
| 방장이 아닌 사람의 여행 정보 수정·방장 넘기기·내보내기 | 403 | 방장만 할 수 있어요. |
| 남의 이름 고치기(방장 아님) | 403 | 다른 멤버 이름은 방장만 고칠 수 있어요. |
| CSRF 토큰이 없거나 틀림 (바꾸는 요청 모두) | 403 | 페이지를 새로 고친 뒤 다시 시도해 주세요. |

## 12/18 이후 (이름만)

방장 넘기기·나가기, 이름 수정·내보내기는 위 '방과 멤버'로 옮겼다.

초대 링크 재발급, 항공사 목록, 가방 닫기 전 확인, 현황 공유, 정산 공유

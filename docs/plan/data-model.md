# 데이터 모델: naneozim 1차

**작성일**: 2026-12-06 · **상태**: 초안 확정, 기준 데이터(`carriage_rule`)의 세부 컬럼은 SP3 결과를 보고 맞춘다 · **근거**: [GLOSSARY](../../GLOSSARY.md) · [스토리](../product/stories.md) · [기술 전제](tech-stack.md) · [결정 기록](../decisions/log.md)

정해진 동작은 스토리를 따르고, 이 문서는 그 동작을 담는 테이블과 제약만 적는다. 이름 규칙은 [conventions.md](conventions.md) 7장을 따른다(snake_case, 단수형).

## 원칙

- **저장하지 않고 계산한다:** 정산, 진행률, 필수 미체크, 가방 남은 정도, 반입 검사 결과. 볼 때마다 짐·지출·규칙에서 계산한다. 확정 시각과 확인한 경고의 버전을 저장한다.
- **짐은 테이블 하나:** `item` 한 테이블에 분류를 두고, JPA 단일 테이블 상속으로 `SharedItem` · `RequiredItem` · `PersonalItem`을 나눈다. 필수 짐의 멤버별 값은 `required_item_state`에 둔다([ADR 0001](../decisions/adr/0001-required-item-shared-name-per-member-state.md), [ADR 0006](../decisions/adr/0006-single-item-table.md)).
- **지우기:** 짐과 지출은 행을 지운다. 멤버는 지우지 않고 `left_at`만 적는다(지출과 정산에 남아야 하므로). 보관 기간이 지난 방은 멤버까지 통째로 지운다([보관 기준](privacy-beta.md#보관-기준과-회신-기한)).
- **단위:** 무게는 g 정수, 금액은 원 정수(`bigint`), 날짜는 `date`, 시각은 `timestamptz`.
- **ID:** `bigint`. 테이블마다 시퀀스를 두고 증가 폭을 JPA `allocationSize`(50)와 맞춘다. 배치 insert를 쓰기 위해서다([ADR 0002](../decisions/adr/0002-postgresql.md)). `user`는 PostgreSQL 예약어라 `app_user`로 쓴다.
- **동시 요청:** 참여·나가기·방장 넘기기와 필수 짐의 멤버별 값 행 만들기(필수 짐 추가, 참여)는 `trip` 행을 잠근다. `item`과 `expense`는 `version`으로 낙관적 락을 건다.

## ERD

```mermaid
erDiagram
  app_user ||--o{ member : "참여"
  app_user ||--o{ favorite_item : "자주 챙기는 짐"
  trip ||--o{ member : ""
  trip |o--o| member : "host_member_id"
  trip ||--o{ invite : ""
  member ||--o| member_baggage : ""
  trip ||--o{ item : ""
  member ||--o{ item : "owner (개인)"
  member ||--o{ item : "assignee (공용)"
  item ||--o{ required_item_state : "필수"
  member ||--o{ required_item_state : ""
  trip ||--o{ expense : ""
  member ||--o{ expense : "payer / registered_by"
  item |o--o| expense : "구매 지출"
  expense ||--|{ expense_share : ""
  member ||--o{ expense_share : ""
  catalog_item ||--o{ catalog_alias : ""
  catalog_item ||--o{ carriage_rule : ""
  catalog_item ||--o{ carriage_review : ""
  catalog_item ||--o{ packing_template : ""
  catalog_item |o--o{ item : "품목 연결"
  catalog_item |o--o{ favorite_item : "품목 연결"
```

## 사람과 여행방

### AI 사용량 (S23)

`ai_daily`는 사용자·KST 날짜·TEXT/PHOTO별 호출 수이며 탈퇴 시 삭제한다. `ai_month`는 KST 월 첫날별 전체 서비스의 예약 포함 금액(원)이다. 개인 식별자와 원문은 월 집계에 넣지 않는다.

### `ai_preference` (S23)

`user_id`(app_user FK, 탈퇴 시 삭제)와 `channel`(TEXT, PHOTO)이 복합 PK다. `enabled`는 허용 여부, `notice_version`은 선택 당시 안내 버전이고 `changed_at`은 마지막 설정 저장 시각이다. 현재 버전의 행이 없으면 미선택이다.

### `app_user`
| 컬럼 | 타입 | 제약 |
|---|---|---|
| id | bigint | PK |
| kakao_user_id | bigint | NOT NULL, UNIQUE |
| created_at | timestamptz | NOT NULL |

### `trip`
| 컬럼 | 타입 | 제약 |
|---|---|---|
| id | bigint | PK. 내부 FK·조인에만 쓰고 밖으로 내보내지 않는다 |
| public_id | varchar(16) | NOT NULL, UNIQUE. 주소·API의 여행방 ID. 무작위 72비트 base64url 12자([ADR 0009](../decisions/adr/0009-trip-public-id.md)) |
| cover_id | integer | 1~20, 미선택과 기존 여행은 NULL |
| trip_name | varchar(30) | 앞뒤 공백을 지운 1~30자. 기존 방은 NULL |
| destination | varchar(20) | NOT NULL, 앞뒤 공백을 지운 1~20자 |
| route | varchar | NOT NULL, `DOMESTIC` / `INTERNATIONAL` (노선) |
| lodging_type | varchar | NULL. 12/18에는 비워 둔다 |
| start_date, end_date | date | NOT NULL, `end_date >= start_date` |
| host_member_id | bigint | NULL, FK `member`. 닫힌 여행방과 만드는 중에만 NULL |
| closed_at | timestamptz | NULL이 아니면 닫힌 여행방 |
| created_at | timestamptz | NOT NULL |
| beta_cohort | varchar(8) | NULL, `REAL` / `DEMO`(베타 분류). 만들 때만 정하고 바꾸지 않는다. V16 전에 만든 방만 NULL(미분류, 집계에서 뺀다) |

- 지난 출발일 금지는 Asia/Seoul 오늘 기준으로 서버에서 검사한다(DB 제약 아님).
- 만들 때는 `trip`(방장 NULL) → `member` → `trip.host_member_id` 순서로 한 트랜잭션에서 넣는다.

### `member`
| 컬럼 | 타입 | 제약 |
|---|---|---|
| id | bigint | PK |
| trip_id | bigint | NOT NULL, FK |
| user_id | bigint | NULL, FK `app_user`. 탈퇴한 멤버만 NULL |
| name | varchar(10) | NOT NULL, 앞뒤 공백을 지운 1~10자 |
| joined_at | timestamptz | NOT NULL |
| left_at | timestamptz | NULL이 아니면 나간 멤버 |
| withdrawn_at | timestamptz | NULL이 아니면 탈퇴한 멤버. 회원 탈퇴를 한 때 (#469) |
| confirmation_warning | varchar(64) | 확정 때 확인한 경고의 버전. 미확정이면 무시 |
| confirmed_at | timestamptz | NULL이 아니면 목록 확정 |
| last_opened_at | timestamptz | NULL. 이 멤버가 여행방을 마지막으로 연 때. 사이트를 열면 가장 최근 방으로 보낸다 (S3, 2026-12-07) |

- `UNIQUE (trip_id, user_id)`: 다시 참여하면 이 행을 다시 쓴다(`left_at`을 비운다). 짐과 지출이 이어진다.
- `UNIQUE (trip_id, name) WHERE left_at IS NULL`: 나가지 않은 멤버끼리 이름이 겹치지 않는다.
- CHECK `member_withdrawn_ck`: `user_id`가 NULL인 것과 `withdrawn_at`이 있는 것은 늘 같고, `withdrawn_at`이 있으면 `left_at`도 있다. `UNIQUE (trip_id, user_id)`는 NULL끼리 겹쳐도 되어 한 방에서 여러 명이 탈퇴할 수 있다.
- 탈퇴하면 `app_user` 행은 지우고 `member` 행은 이름을 '탈퇴한 멤버'로 바꿔 남긴다([탈퇴 정책](withdrawal.md#1-무엇을-언제-지우나), `DELETE /me`). 번호는 저장하지 않고 읽을 때 방 안의 `withdrawn_at`, `id` 순서로 센다.
- 6명 제한은 `trip` 행을 잠그고 나가지 않은 멤버 수를 센다.

### `invite`
| 컬럼 | 타입 | 제약 |
|---|---|---|
| id | bigint | PK |
| trip_id | bigint | NOT NULL, FK |
| token | varchar | NOT NULL, UNIQUE. 무작위 128비트 이상, base64url |
| created_at | timestamptz | NOT NULL |
| revoked_at | timestamptz | NULL이 아니면 폐기 |

- `UNIQUE (trip_id) WHERE revoked_at IS NULL`: 쓸 수 있는 링크는 여행방마다 하나다.
- 만료는 없다. 없는 토큰, 폐기된 토큰, 닫힌 여행방의 토큰은 모두 404 `INVITE_NOT_FOUND`로 같게 돌려준다.

### `member_baggage`
허용량을 정하지 않은 멤버는 행이 없다.

| 컬럼 | 타입 | 제약 |
|---|---|---|
| member_id | bigint | PK, FK |
| no_flight | boolean | NOT NULL. 항공편 없음 |
| cabin_allowance_g, checked_allowance_g | integer | `no_flight`이면 NULL, 아니면 NOT NULL이고 0 ~ 100,000 |
| bag_weight_g | integer | NOT NULL, 기본 0, 0 ~ 100,000. 위탁 가방 무게. 위탁 허용량이 0이면 기내 합계에 더한다 |
| updated_at | timestamptz | NOT NULL |

12/18 이후 항공사 선택은 `airline_id`(NULL 허용)와 `airline` 기준 테이블을 덧붙인다.

## 짐

### `item`
| 컬럼 | 타입 | 공용 | 필수 | 개인 |
|---|---|---|---|---|
| id | bigint | ● | ● | ● |
| trip_id | bigint NOT NULL | ● | ● | ● |
| category | varchar NOT NULL | `SHARED` | `REQUIRED` | `PERSONAL` |
| name | varchar(20) NOT NULL, 앞뒤 공백을 지운 1~20자 | ● | ● | ● |
| catalog_item_id | bigint NULL, FK | 품목과 맞으면 | 〃 | 〃 |
| owner_member_id | bigint FK | NULL | NULL | NOT NULL |
| assignee_member_id | bigint FK | NULL = 미정 | NULL | NULL |
| quantity | integer ≥ 1 | ● | NULL | ● |
| weight_g | integer ≥ 0 | NULL 허용(무게 미입력) | NULL | NULL 허용 |
| weight_estimated | boolean | ● | NULL | ● |
| weight_source | varchar(20) | `USER` / `CATALOG` / `AI`. NULL = 무게가 없거나 S25 전에 저장해 모름 | NULL | 공용과 같다 |
| conditions | jsonb | 추가 조건(S25). NULL = 아는 것 없음 | NULL | 공용과 같다 |
| location | varchar | `CABIN` / `CHECKED`, NULL = 위험 품목의 위치 미선택 | NULL | `CABIN` / `CHECKED` / `ON_BODY`, NULL = 위험 품목의 위치 미선택 |
| visible | boolean | NULL(항상 공개) | NULL | NOT NULL, 기본 false |
| needs_purchase | boolean | NOT NULL | NULL | NULL |
| checked | boolean | NOT NULL | NULL | NOT NULL |
| version | bigint NOT NULL | ● | ● | ● |
| created_at, updated_at | timestamptz | ● | ● | ● |

- 표의 NULL·NOT NULL 조합은 분류별 `CHECK`로 강제한다. 주인·담당자는 (`member_id`, `trip_id`) FK로 그 방의 멤버만 가리킨다.
- 무게가 없으면 예상 무게일 수 없다(`weight_estimated`가 true면 `weight_g`가 있다). `required_item_state`도 같다.
- 공용 짐의 `checked`는 담당자가 챙겼는지다. 담당자가 바뀌면 false로 되돌리고, `location`은 새 담당자의 기본값(위탁, 위탁 허용량이 0이면 기내, 위험 품목이면 NULL)으로 되돌린다.
- 무게 미입력, 위험 품목의 위치 미선택은 확정할 때 서버가 막는다(DB 제약 아님).
- 인덱스: `(trip_id, category)`, `owner_member_id`, `assignee_member_id`.

### `required_item_state`
필수 짐의 멤버별 값이다.

| 컬럼 | 타입 | 제약 |
|---|---|---|
| item_id | bigint | PK, FK `item`(필수만), 짐을 지우면 함께 지운다 |
| member_id | bigint | PK, FK (`member_id`, `trip_id`) → `member`. 그 짐의 방 멤버만 |
| trip_id | bigint | NOT NULL. 짐과 멤버가 같은 방인지 FK로 확인하려고 둔다 |
| item_category | varchar | NOT NULL, 늘 `REQUIRED`. FK (`item_id`, `trip_id`, `item_category`) → `item`으로 같은 방의 필수 짐만 가리킨다. 값 행이 남아 있으면 필수 짐의 분류를 바꿀 수 없다 |
| quantity | integer | NOT NULL, ≥ 1 |
| weight_g | integer | NULL 허용 |
| weight_estimated | boolean | NOT NULL |
| weight_source | varchar(20) | `USER` / `CATALOG` / `AI`. NULL = 무게가 없거나 모름 |
| conditions | jsonb | 이 멤버의 추가 조건. NULL = 아는 것 없음 |
| location | varchar | `CABIN` / `CHECKED` / `ON_BODY`. NULL = 위험 품목의 위치 미선택 |
| checked | boolean | NOT NULL, 기본 false |
| updated_at | timestamptz | NOT NULL |

- **행이 생기는 때는 두 가지뿐이다.** 필수 짐이 추가되면 나가지 않은 모든 멤버에게 그 짐의 행이 생긴다. 멤버가 처음 참여하면 그 멤버에게 모든 필수 짐의 행이 생긴다. 둘 다 `INSERT … ON CONFLICT DO NOTHING`이라 이미 있는 행과 체크는 덮어쓰지 않는다. 다시 참여한 멤버의 행은 그대로 남고, 나가 있던 동안 추가된 필수 짐의 행만 새로 생긴다.
- 새 행의 기본값은 수량 1, 품목의 예상 무게, 위치는 위탁(위탁 허용량이 0이면 기내), 체크 안 함이다. 품목에 `default_location`이 있으면(여권·신분증·지갑) 그 위치를 쓴다. 위험 품목이면 위치를 비워 둔다(직접 골라야 확정).
- 같은 품목의 개인 짐이 있어도 합치지 않는다.

### `item_create_request` (S25)

짐 추가의 재전송을 막는 기록이다. 짐과 같은 트랜잭션에서 남겨 실패한 요청의 키는 남지 않는다. 저장 목록에서 여러 짐을 추가할 때(`items/batch`, S28)는 요청의 키와 행 ID로 만든 키를 짐마다 한 행씩 남긴다.

| 컬럼 | 타입 | 제약 |
|---|---|---|
| member_id | bigint | PK. FK가 없다. 방을 정리하면 매일 정리가 주인 없는 기록을 지운다 |
| user_id | bigint | NOT NULL, FK `app_user`. 계정을 지우면 함께 지운다. 멤버 행은 탈퇴해도 남아 계정에 딸리게 했다 |
| idempotency_key | uuid | PK |
| request_hash | char(64) | NOT NULL. 본문의 SHA-256. 짐 이름은 남기지 않는다 |
| item_id | bigint | 만든 짐. FK가 없다. 짐을 지운 뒤 다시 온 요청이 짐을 또 만들지 않게 번호를 남긴다 |
| created_at | timestamptz | NOT NULL |

### `trip_create_request` (S1)

여행방 만들기의 재전송을 막는 기록이다(#749). 키를 먼저 넣어 동시에 온 같은 요청을 기다리게 하고, 같은 트랜잭션에서 방을 만든다. 실패한 요청의 키는 남지 않는다. 본문은 비교하지 않으므로 해시도 남기지 않는다.

| 컬럼 | 타입 | 제약 |
|---|---|---|
| user_id | bigint | PK, FK `app_user`. 계정을 지우면 함께 지운다 |
| idempotency_key | uuid | PK |
| trip_id | bigint | FK `trip`. 방을 지우면 함께 지운다. 방을 만드는 동안만 비어 있다 |
| created_at | timestamptz | NOT NULL |

### `favorite_item` (S28)

자주 챙기는 짐. 계정에 저장하는 기본값이고 `item`과 이어지지 않는다. 고치거나 지워도 여행방의 짐은 그대로다.

| 컬럼 | 타입 | 제약 |
|---|---|---|
| id | bigint | PK |
| user_id | bigint | NOT NULL, FK `app_user`. 계정을 지우면 함께 지운다 |
| name | varchar(20) | NOT NULL, 앞뒤 공백을 지운 1~20자 |
| catalog_item_id | bigint | FK `catalog_item`. 이름과 맞춘 품목이나 고른 품목. 없으면 NULL |
| identity_key | text | NOT NULL, `(user_id, identity_key)` UNIQUE. 품목이 있으면 `c:<품목 ID>`, 없으면 `n:<정규화한 이름>` |
| quantity | integer | NOT NULL, 1 이상 |
| weight_g | integer | 0 이상(1개당). NULL이면 무게 미입력 |
| weight_estimated | boolean | NOT NULL. 품목의 예상 무게로 채웠으면 true |
| location | varchar(20) | `CABIN` / `CHECKED` / `ON_BODY`. NULL이면 기본 위치를 정하지 않음 |
| conditions | jsonb | 추가 조건(S25). `item.conditions`와 같은 모양. NULL이면 아는 것 없음. 여행의 짐에는 본인이 확인한 값만 쓴다 |
| version | bigint | NOT NULL, 수정 충돌 검사 |
| created_at, updated_at | timestamptz | NOT NULL |

키는 저장할 때의 품목 사전으로 정한다. 품목이나 별칭을 더하는 마이그레이션은 그 이름의 `n:` 행을 새 품목으로 옮긴다(이미 `c:` 행이 있으면 그대로 둔다). 옮기지 않으면 같은 이름이 두 줄이 될 수 있다. `recommendation_exclusion`의 `n:` 행도 같이 옮긴다. 옮기지 않으면 뺀 짐을 다시 추천하고, 다시 저장해도 옛 제외가 남는다. 별칭을 빼거나 다른 품목으로 옮길 때는 이미 저장한 `c:` 행을 바꾸지 않는다. 같은 이름을 다시 저장하면 옛 품목과 새 품목(품목이 없으면 이름 키)으로 두 줄이 될 수 있다. 추천 제외도 옛 품목에 남아, 새로 넣은 같은 이름의 짐은 다시 추천될 수 있다(V29의 수영모·랜턴).

이름 키는 NFC로 맞추고 Java의 `[\s\p{Z}]`에 해당하는 문자만 지운 뒤 소문자로 바꾼다. SQL에서는 `favorite_key`가 같은 규칙을 적용한다. V26은 이름이 남아 있는 행의 키를 다시 만든다. 원본 짐이 삭제되거나 버전이 바뀐 노출 이력은 옛 키에서 공백을 정리하므로 이미 지워진 U+0085를 복원할 수 없다.

표는 V22_2(S27)가 만들고 V24가 `version`과 시각을 더했다. 반복 추천의 저장(S27)과 직접 저장(S28)이 같은 표와 키를 쓴다. 추천 제외는 같은 키를 쓰는 `recommendation_exclusion`(`id`, `user_id`, `identity_key`, `name`)에 있다. 저장 목록에서 지우면 같은 키로 넣고, 직접 다시 저장하거나, 다른 저장한 짐을 고쳐 같은 짐이 되거나, 해제하면 지운다. V30이 `conditions`를 더했다. `weight_source`는 아직 이 표에 없고, NULL을 허용하는 새 컬럼으로 더할 수 있다.

### 짐 분류
- `item.category`는 추가할 때 정한다. 수정 요청에서 분류가 다르면 거부하며 `item`과 멤버별 `required_item_state`를 그대로 둔다.

## 경비

### `expense`
| 컬럼 | 타입 | 제약 |
|---|---|---|
| id | bigint | PK |
| trip_id | bigint | NOT NULL, FK |
| title | varchar(20) | NOT NULL, 앞뒤 공백을 지운 1~20자 |
| amount_won | bigint | NOT NULL, 1 ~ 100,000,000 |
| payer_member_id | bigint | NOT NULL, FK. 결제자 |
| registered_by_member_id | bigint | NOT NULL, FK. 등록자 |
| item_id | bigint | NULL, UNIQUE, FK `item`. 구매 지출이면 공용 짐 |
| idempotency_key | uuid | NOT NULL, UNIQUE |
| version | bigint | NOT NULL |
| created_at, updated_at | timestamptz | NOT NULL |

- 같은 멱등키로 다시 요청하면 처음 만든 지출을 그대로 돌려준다.
- 구매 지출이 있는 공용 짐을 지우면 같은 트랜잭션에서 지출부터 지운다.

### `expense_share`
| 컬럼 | 타입 | 제약 |
|---|---|---|
| expense_id | bigint | PK, FK, 지출을 지우면 함께 지운다 |
| member_id | bigint | PK, FK |

- 1인당 금액은 저장하지 않는다. `amount_won ÷ 인원`의 몫을 나눌 사람이 내고, 남는 원은 결제자가 부담한다. 결제자가 나눌 사람에 없어도 같다.

## 의견

### `feedback`
| 컬럼 | 타입 | 제약 |
|---|---|---|
| id | bigint | PK |
| user_id | bigint | NOT NULL, FK `app_user`. 계정을 지우면 함께 지운다 |
| category | varchar(16) | NOT NULL, `BUG` / `INCONVENIENCE` / `SUGGESTION` / `PRAISE` |
| text | varchar(1000) | NOT NULL, 앞뒤 공백을 지운 1~1000자 |
| screen | varchar(100) | NOT NULL, 1~100자 |
| version | varchar(40) | NOT NULL, 1~40자 |
| idempotency_key | uuid | NOT NULL, `(user_id, idempotency_key)` UNIQUE |
| p0_alert | varchar(7) | 기본 NULL. 운영자가 긴급으로 판정하면 `PENDING`, Discord 전송 확인 뒤 `SENT`. 의견을 지우면 함께 사라진다 |
| sync_status | varchar(16) | NOT NULL, 접수 `PENDING`(기본), 운영자 승인 `APPROVED`, 시트에서 ID 확인 또는 저장 성공 `SENT`, 삭제 대기 `ERASING`(다른 상태로 전환 불가) |
| approved_summary | varchar(1000) | `PENDING`·`ERASING`이면 NULL, `APPROVED`·`SENT`이면 비식별 요약 필수. 공백뿐인 값, 수식 접두사, 원문 그대로는 거부 |
| created_at | timestamptz | NOT NULL |

### `erased_feedback_key`

개별 삭제 때 계정 ID `user_id`(bigint, app_user FK, ON DELETE CASCADE)와 계정 ID·멱등키를 함께 해시한 `key_hash`(bytea)를 복합 PK로 두고 최초 응답의 `feedback_id`(bigint)만 남긴다. 삭제한 의견을 참조하는 FK는 두지 않는다. 의견 보관 기한에 운영자가 함께 정리한다.

### `feedback_daily_report`

한국 시간으로 일일 보고를 마친 접수일 `day_kst`(date, PK)만 저장한다. 의견·계정 ID와 건수는 저장하지 않는다.

## 기준 데이터

SQL로 직접 고친다. 처음 데이터는 Flyway로 넣는다.

| 테이블 | 컬럼 | 비고 |
|---|---|---|
| `catalog_item` | id, name, default_weight_g, restricted, purpose_tag, default_location | `default_location`(`CABIN` / `ON_BODY`)은 개인·필수 짐의 기본 위치다. NULL이면 공통 규칙(위탁, 위탁 허용량이 0kg이면 기내)을 따르고, 여권·신분증·지갑만 `ON_BODY`다. 공용 짐에는 쓰지 않고 `restricted`가 앞선다. 품목마다 대표 용도 태그(`purpose_tag`, 공백만으로 된 값과 NULL 금지)를 하나 둔다. 직전 버전이 열을 생략하면 `미분류`로 저장한다. 별칭은 해당 품목의 태그를 공유한다. 여행지 추천은 별도 `tag_item`을 쓴다. `restricted`는 위험 품목(위치를 직접 골라야 확정)이고 규칙이 있는지와 따로 정한다. 위탁을 금지하는 규칙을 넣는 품목은 true로 둔다. 노선별 검토 상태는 `carriage_review`에서 조회한다 |
| `catalog_alias` | alias(UNIQUE, 정규화한 이름), catalog_item_id | 짐 이름을 품목과 맞출 때 쓴다. 정규화는 NFC, 공백을 모두 지움, 영문 소문자. 품목 이름도 별칭으로 넣는다 |
| `carriage_rule` | id, catalog_item_id, route(NULL = 둘 다), location, verdict(`ALLOWED` / `FORBIDDEN` / `LIMITED`), max_quantity, volume_dependent, note, source_url, effective_date, scope, manual_check_required | 적용 범위는 일반 `GENERAL`·특정 항공사 `CARRIER_ONLY`·미상 `UNKNOWN`. 기본값은 미상과 수동 확인 필요. 용량에 따라 달라지는 규칙은 '확인 필요'로 판정한다 |
| `carriage_rule_condition` | id, carriage_rule_id, input(`BATTERY_WH` / `CONTAINER_ML` / `BLADE_LENGTH_CM` / `TOOL_LENGTH_CM`), applies_to(`AEROSOL` / `DRIVER` / `OTHER`, NULL = 늘), max_value, review_over, total_key, max_total_ml, always_review, note, source_url, effective_date | 규칙 하나에 붙는 추가 조건의 기준(S25). `max_value`를 넘으면 그 위치에 실을 수 없고, `review_over`를 넘으면 확인 필요다. `always_review`면 출처끼리 달라 기준 안이어도 확인 필요다(손소독제). 경계값은 허용이다. `total_key`가 같은 내 짐의 용기 용량 × 수량을 합쳐 `max_total_ml`과 견준다. 기준이 있는데 값을 모르면 '확인 필요'다. 값은 [출처 검토](ai-carriage-sources.md) 8장 |
| `carriage_review` | catalog_item_id + route (PK), status, reviewed_at, review_due_at, evidence, rule_version | 국내·국제별 미검토(`UNREVIEWED`), 검사 제외(`EXEMPT`), 규칙 적용(`RULED`). 검토를 마치면 검토일·재검토일·근거가 필요하다. 그 품목·노선의 규칙이나 조건 기준을 고치면 `rule_version`을 올린다. 품목별 결과는 [반입 규칙 출처 검토](ai-carriage-sources.md#7-반영한-결과-r07) 7장 |
| `packing_template` | id, route(NULL = 둘 다), lodging_type(NULL = 모두), category, catalog_item_id, base_quantity, per_night_quantity, sort_order | 12/18에는 노선으로만 고른다. 수량은 `base_quantity + per_night_quantity × 박 수`이고, 0이면 그 품목을 만들지 않는다(당일치기) |

**반입 검사 판정**(계산): 해당 노선에서 검토 기한이 유효한 검사 제외 품목만 '검사 불필요'다. 미등록·미검토·적용 범위 불명·수동 확인 대상·기한 경과는 '확인 필요'다. 위치별 규칙은 노선 전용을 공통보다 우선하고, 개수 제한은 같은 품목(별칭 포함)의 수량을 실제 운반자별로 합쳐 본다. 항공편 없음인 멤버는 검사하지 않는다.

## 자동 분배 미리보기

`distribution_preview`는 방의 멤버와 로그인 세션 해시별로 마지막 계산 요청 하나를 둔다. 최적안에만 무작위 ID, 공용 짐 배정, 계산 입력의 SHA-256 비교값과 15분 만료 시각을 저장한다. 만료 시각부터 적용할 수 없고 정리 작업에서 삭제한다. 계정이나 멤버 행이 삭제되면 함께 지운다.

`distribution_requests`는 세션을 합쳐 멤버별 최근 요청 시각을 최대 5개 보관한다. 계정·멤버 삭제 시 함께 지운다.

`distribution_receipt`는 적용에 성공한 멤버와 멱등키별로 미리보기 ID와 적용한 공용 짐 ID 목록을 24시간 보관한다. 미리보기를 다시 만들거나 지워도 영수증은 유지하며, 계정·멤버 삭제 시 함께 지운다.

## 세션

Spring Session JDBC의 기본 테이블(`spring_session`, `spring_session_attributes`)을 Flyway로 만든다.

## 12/18 이후에 덧붙일 것

| 기능 | 바뀌는 곳 |
|---|---|
| 항공사 선택 (S18) | `airline` 테이블, `member_baggage.airline_id` |
| 숙소 유형별 목록 (S5) | `trip.lodging_type` 채우기 |
| 지난 여행 저장 (S29) | `member.favorite_reviewed`는 건너뛰거나 저장한 뒤에만 참이다. 방을 나가거나 계정 연결이 끊기면 초기화한다. 개인 저장 목록은 기존 `favorite_item`을 쓴다. |
| 반복 추천 (S27) | `item_recommendation`은 멤버·품목마다 한 번 노출하고 같은 요청을 batch로 묶는다. `favorite_item`과 `recommendation_exclusion`은 계정·품목마다 유일하다. 세 표 모두 계정 삭제 시 함께 지운다. |
| 개인 짐 등록 경로 (S27) | `item.registration_source`는 직접 입력 DIRECT, 여행지 추천 SUGGESTED, 기본 짐 직접 선택 DEFAULT_DIRECT, 자동 선택 DEFAULT_AUTO, 사진 신규 PHOTO, 저장 목록 FAVORITE를 구분한다. 기존 행은 NULL이다. |
| 여행지 맞춤 초기 짐 (AI·T) | `member.initial_items_chosen_at`(처음 개인 짐을 고른 시각, 기존 멤버는 참여 시각으로 채움), `trip_recommendation`·`destination_profile`·`tag_item`([AI 짐 추천 설계](ai-packing.md#7-여행지-맞춤-초기-짐-추천) 7장) |
| 이름 매칭 (AI·N) | `catalog_suggestion`: 이름별 후보 저장. 키는 (`name_key` 민감정보를 지우고 정규화한 이름, `catalog_version` 보낸 품목 목록(번호·표준명)의 지문, `prompt_version`), 값은 `catalog_item_ids BIGINT[]`(1~3개. 예전에 저장된 빈 배열은 읽지 않는다)와 `created_at`. 후보가 있는 결과만 저장하고, 품목을 더하거나 빼거나 이름을 바꾸거나 지시문이 바뀌면 키가 달라져 예전 행은 읽지 않는다 |

# backend

Spring Boot 4.1 · Java 21 · Gradle(Kotlin DSL). 루트 `CLAUDE.md`와 [협업 컨벤션](../docs/plan/conventions.md)을 함께 따른다. 여기에는 백엔드 코드를 쓸 때 매번 필요한 것만 둔다. 이슈 작업 흐름은 [에이전트 하네스](../docs/plan/agent-harness.md)(`/be-issue <번호>`)를 따른다.

## 계약

- **`openapi.yaml`이 API 계약이다.** 프론트는 여기서 타입을 생성하고, 백엔드 컨트롤러·DTO는 손으로 쓴다. DTO는 그 패키지의 `api` 계층(공용 오류는 `common.error`)에 명세 스키마 이름 그대로 레코드로 둔다. 로그인 사용자는 `@AuthenticationPrincipal LoginUser`로 받는다.
- 코드가 명세와 맞는지는 계약 검사가 본다: `IntegrationTest`의 MockMvc가 모든 응답의 상태 코드와 본문을 `openapi.yaml`과 대조하고, 다르면 `./gradlew check`가 실패한다(`support/OpenApiContract`). 테스트에서만 쓰는 컨트롤러는 `/test-`로 시작하는 주소에 둔다. 명세 밖 운영 주소는 헬스 체크(`/actuator/health`, 로그인 없이 열림)와 서버 안의 내부 포트 8081로만 보는 지표(`/actuator/metrics`, `common.security.InternalPort`) 둘이다. 배포는 [infra/README.md](../infra/README.md). 구현하지 않은 주소는 404 `NOT_FOUND`다.
- 명세의 operation과 컨트롤러 주소가 맞는지는 operation 대조가 본다(`support/OperationCoverage`). 명세에 먼저 들어온 operation에는 `x-not-implemented: true`가 붙어 있고, **구현하면 같은 PR에서 뗀다.** 떼는 것은 계약 변경이 아니라 묻지 않는다.
- API를 바꿀 때는 `openapi.yaml`을 먼저 고치고(사람 확인) 그다음 코드와 테스트를 고친다. 명세를 바꿔야 하면 혼자 바꾸지 않는다. 프론트와의 계약이라 [결정 대기](../docs/decisions/open.md)에 쓰고 묻는다.
- 주소는 `/api`(`server.servlet.context-path`)이고 버전은 붙이지 않는다.

## 구조

- 패키지는 도메인별, 안에 `api` / `application` / `domain` / `infra`. 의존 방향은 [ADR 0007](../docs/decisions/adr/0007-package-dependency-direction.md)을 따른다.
- 엔티티를 응답으로 내보내지 않는다. 응답은 보는 멤버 기준으로 `view`의 조립기에서 만든다([ADR 0004](../docs/decisions/adr/0004-viewer-scoped-responses.md)). 남의 비공개 짐은 쿼리 단계에서 합계만 가져온다.
- `@Transactional`은 `application` 계층에만 둔다. 컨트롤러에 붙이지 않는다.
- 여러 쿼리로 한 응답을 만드는 읽기는 `@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)`로 한 스냅샷에서 읽는다(홈, 내 짐, 다른 멤버의 짐, 정산, 반입 미리보기). 읽고 쓰는 트랜잭션은 격리 수준을 올리지 않고 행 잠금 순서로 맞춘다(PostgreSQL은 REPEATABLE READ에서 잠금을 기다린 행이 바뀌면 직렬화 오류를 낸다). 쓰기 잠금(`FOR UPDATE`·UPDATE)은 `trip` → `member` → `item` → `expense` 순서로 잡는다(나가기, 구매 지출, 지출 수정). 멤버가 나가지 못하게 막는 `FOR SHARE`도 같은 순서다. 공용 짐 추가·수정·담당자 정하기·체크는 부른 사람과 새 담당자(수정과 담당자 정하기는 지금 담당자도, #659, #667)를 ID 순서로 짐 행보다 먼저 잠그고, 부른 사람이 그 사이 나갔으면 404다(`ItemLocks`, #484). 개인·필수 짐의 수정·체크만 반대로 짐 행 뒤에 부른 사람을 잠근다(회원 탈퇴와 같은 순서). 필수 짐 이름 변경과 삭제는 `trip`과 짐 행 뒤에 모든 멤버를 ID 순서로 잠근다. 공용 짐 삭제는 `trip` 뒤, 짐 행 앞에 모든 멤버를 잠근다(#667). 그래서 멤버를 잡은 지출 등록은 공용 짐만 잠근다. 지출 등록·수정·삭제는 부른 사람과 넣을 멤버를 ID 순서로 짐·지출 행보다 먼저 잠그고, 부른 사람이 그 사이 나갔으면 404다(#473). 지출 등록은 그보다 먼저 `trip` 행을 INSERT의 FK 검사와 같은 `FOR KEY SHARE`로 잠근다(멤버를 잡은 채 `trip`을 기다리면 필수 짐 추가와 교착한다).
- 짐은 분류와 관계없이 `item` 테이블 하나다([ADR 0006](../docs/decisions/adr/0006-single-item-table.md)).

## 오류

- 모든 4xx·5xx는 `{ code, message }`. 409 중 일부만 `latest`를 더하고, 그 타입은 operation마다 명세에 있다(`ItemConflictResponse` 등). `code`는 `ErrorCode` enum(명세의 20개)만 쓴다. 목록과 경우별 message는 [api.md 오류 코드](../docs/plan/api.md#오류-코드).
- 멤버가 아닌 방, 남의 개인 짐은 **404**(없는 것과 같은 응답). 보이지만 권한이 없으면 **403**. 여행방 경로(`/trips/{tripId}/**`)의 멤버 확인은 `member.api.TripMembershipInterceptor`가 먼저 하고, 서비스도 `Membership.requireMemberId`로 내 멤버 ID를 얻으며 다시 본다. 여행방 아래 API는 경로 변수 이름을 `tripId`로 둔다(`TripMembershipGuardTest`가 이 이름으로 모든 API를 모아 비멤버 404를 본다). 경로의 `tripId`는 공개 ID이고 인터셉터가 내부 ID로 바꿔 넘기므로 컨트롤러는 `@PathVariable long tripId`로 받는다. 응답에 방 ID를 낼 때는 `Trip.getPublicId()`를 쓴다([ADR 0009](../docs/decisions/adr/0009-trip-public-id.md)).
- 세션은 계정이 지워진 뒤에도 남을 수 있다. 계정에 새 기록을 붙이는 서비스(방 만들기, 참여, 의견, 멱등키가 있는 짐 추가)는 트랜잭션 맨 앞에서 `common.security.LoginAccounts.lock`을 부른다(없으면 401, 잠금 순서 `app_user` → `trip` → `member`). 매 요청마다 보지는 않는다.
- JPA의 `PESSIMISTIC_WRITE`는 PostgreSQL에서 `FOR NO KEY UPDATE`라 `FOR KEY SHARE`(FK 검사)와 부딪치지 않는다. 부른 사람의 개인 기록을 만드는 쓰기(개인 짐, 수하물)는 `trip`을 기다렸다고 끝난 것이 아니니 `member` 행을 잠그며 `left_at`을 다시 본다(#467). 있는 개인 기록을 고치는 쓰기도 같다. 회원 탈퇴가 행을 지우므로 필수 짐 값은 멤버를 잠근 뒤 읽는다(#470).
- 회원 탈퇴(`withdrawal`)는 `app_user` → `trip`(id 순서, `FOR UPDATE`) → 내 개인 짐 → `member` → 공용 짐 순서로 잠근다. 개인 짐 수정이 짐을 잡은 채 `member`를 기다려서 개인 짐만 앞에 둔다. 계정·멤버에 딸린 표를 더하면 `AccountErasure`와 `infra/reapply-withdrawals.sql`에도 더한다.
- 동시 수정 충돌은 409와 `latest`. 짐·지출은 `version`(낙관적 락), 참여는 `trip` 행 잠금, 지출 등록은 `Idempotency-Key` UNIQUE.
- 오류는 `ApiException.of`·`withMessage`·`conflict`로 던진다. DB 제약·락 예외(UNIQUE 위반, `@Version` 충돌)는 `application`에서 `ApiException`으로 바꾼다. 새면 500 `INTERNAL_ERROR`가 된다. 이 예외는 커밋할 때 메서드 밖에서 나므로 try 안에서 `flush`하거나 `version`을 직접 비교한다. PostgreSQL은 제약 위반 뒤 그 트랜잭션에서 다시 읽을 수 없으니, 중복 키는 `INSERT … ON CONFLICT DO NOTHING` 뒤 조회한다. `latest`에는 조립기가 부른 사람 기준으로 만든 응답 DTO만 넣고, 부른 사람이 볼 수 없는 것(비멤버의 방, 남의 개인 짐: 없는 ID와 같은 404)은 `version` 비교보다 먼저 거른다. 순서가 바뀌면 409의 `latest`로 비공개 짐이 샌다(ADR 0004). 담당자·등록자 같은 역할의 403은 `version` 비교 뒤에 둔다. 공용 짐 체크 경쟁에서 진 사람은 403이 아니라 409와 `latest`를 받아야 한다(api.md 공용 짐).

## DB

- 스키마는 Flyway로만 바꾼다. `V<번호>__<설명>.sql`. **`main`에 들어간 마이그레이션은 고치지 않고** 새 번호로 덧붙인다.
- 테이블·컬럼은 snake_case 단수형. 제약과 컬럼은 [데이터 모델](../docs/plan/data-model.md).
- 나간 멤버까지 읽어 이름을 보이는 쿼리는 `m.name` 대신 `member.domain.MemberNames.DISPLAY_NAME`을 쓴다. 탈퇴한 멤버의 번호를 여기서 센다(#469).
- 무게는 g 정수, 금액은 원 단위 `long`, 날짜는 `DATE`, 시각은 `timestamptz`, 오늘은 Asia/Seoul.

## 테스트

- Testcontainers PostgreSQL로 돌린다. 반드시 지킬 기준(담당자 중복 없음, 비공개 정보 0건, 정산 차액 합계 0, 지출 중복 없음)을 건드리면 [필수 API 테스트](../docs/plan/api.md#필수-api-테스트)가 있어야 한다.
- 테스트 이름은 한국어로 결과를 쓴다: `담당자를_동시에_정하면_한_명만_성공한다()`. 시나리오가 있으면 `@DisplayName("NT33 …")`.
- 버그를 고치면 재현 테스트를 같이 넣는다.

## 커밋·PR

- 브랜치 `<종류>/<스토리>-<설명>`(예: `feat/s5-item-api`), 커밋 `feat(be): …` 한국어 50자 안, 한 커밋에 한 이유. 포맷 변경과 기능 변경을 섞지 않는다.
- PR은 400줄 이하(마이그레이션 데이터 제외). **PR은 사람이 읽고 올린다.** 에이전트는 초안까지 만들고 멈춘다.
- 처음 만드는 엔티티의 영어 이름은 [GLOSSARY](../GLOSSARY.md)에 함께 적는다.

## 명령

```bash
./gradlew compileJava
./gradlew check         # 테스트(계약 검사 포함) + spotlessCheck
./gradlew bootRun       # http://localhost:8080/api
```

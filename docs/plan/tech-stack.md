# 기술 전제: naneozim 1차

**작성일**: 2026-12-02 · **상태**: 확정 · **근거**: [PRD](../product/prd.md) · [스토리](../product/stories.md) · [스프린트 계획](sprint-plan.md) · [ADR](../decisions/adr/)

용어는 [GLOSSARY.md](../../GLOSSARY.md)를 따른다.

## 스택

| 영역 | 결정 |
|---|---|
| 백엔드 | Spring Boot 4.1, Java 21, JPA, Gradle(Kotlin DSL) |
| 프론트엔드 | Vue 3, Vite, TypeScript SPA, Pinia, Tailwind(Figma 변수를 테마로 옮긴다) |
| DB | PostgreSQL 17 ([ADR 0002](../decisions/adr/0002-postgresql.md)). Flyway로 스키마를 관리하고 JPA는 `ddl-auto=validate` |
| 인증 | 카카오 OAuth를 서버가 처리하고, HttpOnly 세션 쿠키와 Spring Session JDBC로 로그인을 30일(쓸 때마다 연장) 유지한다 ([ADR 0003](../decisions/adr/0003-session-cookie-over-jwt.md)). 로그인 확인과 CSRF는 Spring Security, CSRF 토큰은 `XSRF-TOKEN` 쿠키 → `X-XSRF-TOKEN` 헤더 |
| API | REST와 JSON. 명세 먼저: `backend/openapi.yaml`이 프론트와 맞춘 계약이다. 프론트 타입은 openapi-typescript로 여기서 생성하고, 백엔드 컨트롤러·DTO는 손으로 쓴다. 백엔드가 명세와 맞는지는 MockMvc 계약 검사(openapi-request-validator)가 `./gradlew check`에서 잡는다 |
| 실시간 | 12/18에는 화면이 보일 때 5초마다 다시 불러오고, 화면으로 돌아오면 바로 다시 불러온다. 1차에서는 3초 실시간을 하지 않는다(2026-12-07) ([ADR 0005](../decisions/adr/0005-polling-before-realtime.md)) |
| 기준 데이터 | 반입 규칙, 품목, 예상 무게, 기본 목록은 DB 테이블에 둔다. 처음 데이터는 Flyway로 넣고, 고칠 때는 SQL을 직접 실행한다. 관리자 화면은 없다 |

## 백엔드 설계 원칙

- **패키지:** 도메인별로 나눈다. `trip`, `member`, `invite`, `item`, `baggage`, `carriage`(반입 검사), `expense`(지출과 정산), `reference`, `auth`, 자주 챙기는 짐의 `favorite`, AI 추천·이름 분석·사진 분석의 `recommendation`, 의견의 `feedback`, 오류 처리와 보안의 `common`, 여러 패키지를 묶는 흐름(여행방 만들기, 참여)의 `onboarding`, 보는 사람 기준 응답 조립기의 `view`, 보관 기간이 지난 기록을 지우는 `retention`, 회원 탈퇴의 `withdrawal`. 각 패키지 안에 `api` / `application` / `domain` / `infra` 계층을 둔다. 의존 방향은 [ADR 0007](../decisions/adr/0007-package-dependency-direction.md)을 따른다.
- **개인정보:** 엔티티를 그대로 응답하지 않는다. 보는 멤버에 따라 응답 DTO를 한 곳에서 조립하고, 다른 멤버의 비공개 짐은 쿼리 단계에서 무게 합계만 가져온다 ([ADR 0004](../decisions/adr/0004-viewer-scoped-responses.md)).
- **동시 요청:** 참여, 나가기, 방장 넘기기는 여행방 행을 `PESSIMISTIC_WRITE`로 잠근다. 담당자와 지출은 `@Version` 낙관적 락을 쓰고, 충돌하면 409와 최신 값을 돌려준다. 지출 등록은 멱등키에 유니크 제약을 건다.
- **날짜:** 출발일과 종료일은 `DATE`로 저장한다. 오늘은 Asia/Seoul 기준으로 판단한다. 시각은 `timestamptz`로 저장한다.

## 저장소와 개발 환경

- 모노레포: `frontend/`, `backend/`, `infra/`(docker-compose, Nginx), `docs/`
- 로컬: Docker로 PostgreSQL만 띄우고, Spring은 IDE에서, 프론트는 Vite 개발 서버로 실행한다. Vite가 `/api`를 `localhost:8080`으로 넘겨, 배포처럼 같은 주소에서 동작하게 한다. 카카오 Redirect URI는 localhost로 등록한다.

## 테스트와 CI/CD

- **백엔드:** Testcontainers로 실제 PostgreSQL을 띄워 테스트한다. 필수는 PRD의 반드시 지킬 기준이다(담당자 중복 없음, 비공개 정보 미노출, 정산 차액 합계 0, 지출 중복 등록 없음).
- **프론트:** Vitest와 Vue Test Utils로 계산 로직과 화면 상태를 테스트한다. E2E(Playwright)는 12/18 이후로 미룬다.
- **CI:** PR마다 GitHub Actions가 `paths` 필터로 바뀐 쪽만 테스트한다.
- **배포:** main에 머지하면 영향받는 서비스의 이미지를 GHCR에 올리고, 서버에서 digest로 배포한다. 서버 배포는 직렬로 실행하고 공개 HTTPS 검사를 통과한 버전을 복구 기준으로 남긴다.

| 바뀐 곳 | 테스트 | 배포 |
|---|---|---|
| `frontend/**` | 프론트 | 프론트 이미지(Nginx + 정적 파일) |
| `backend/**` | 백엔드 | Spring 이미지 |
| `infra/deploy/**` | 둘 다 | 둘 다 |
| 그 외 `infra/**` | 백엔드·운영 스크립트 | 백엔드와 공통 설정 |
| `docs/**`만 | 없음 | 없음 |

자동 배포 구성이 하루를 넘기면 수동 배포 스크립트로 대신한다.

## 운영

- **배포 환경:** OCI 서버(Ampere A1, arm64) 한 대에 Docker Compose로 Nginx, Spring, PostgreSQL을 올린다. 프론트와 API는 같은 도메인을 쓴다. 구성과 서버 준비는 [infra/README.md](../../infra/README.md).
- **도메인과 HTTPS:** 운영은 DuckDNS 고정 주소를 사용한다. OCI 호스트의 Caddy가 HTTPS를 처리하고 Compose Nginx로 연결한다. 앱의 운영 주소는 `PUBLIC_ORIGIN`으로 관리한다. [운영 구성](../../infra/README.md#https와-도메인)
- **백업:** 운영 PostgreSQL 덤프를 매일 OCI Object Storage 비공개 버킷에 올리고, 3일 만료 규칙으로 늦어도 5일 안에 지운다. 버킷에서 받은 실제 파일을 별도 PostgreSQL 17에 복원했다. [백업과 복원](../../infra/README.md#postgresql-외부-백업과-복원)
- **모니터링:** Actuator health, 컨테이너 로그(`docker compose logs`). 공개 주소·인증서·디스크는 10분마다 검사해 Discord로 알린다. [운영 감시](../../infra/README.md#운영-감시와-discord-알림)

## 분담

A는 프론트, B는 백엔드와 인프라를 맡는다. B가 `backend/openapi.yaml`과 컨트롤러 껍데기를 먼저 만들었고(12/09), A는 생성한 타입과 MSW 가짜 응답으로 화면을 먼저 만든다. 실제 API가 생기면 기능별로 가짜 응답을 걷어낸다. 인일은 다시 나누지 않는다(2026-12-02).

## 남은 확인

- [ ] 외부 백업 실패 알림 연결

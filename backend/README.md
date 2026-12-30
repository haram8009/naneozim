# naneozim backend

Spring Boot 4.1 · Java 21 · Gradle(Kotlin DSL). API 계약은 [`openapi.yaml`](openapi.yaml)이다. 컨트롤러·DTO는 손으로 쓰고, 테스트의 MockMvc가 모든 응답을 이 명세와 대조한다(계약 검사).

## 실행

로컬에 JDK 21이 없어도 Gradle이 받아 온다(foojay).

```bash
./gradlew compileJava
./gradlew check         # 테스트(Testcontainers, Docker 필요, 계약 검사 포함) + spotlessCheck
./gradlew spotlessApply # 포맷 맞추기(google-java-format)
./gradlew bootRun       # http://localhost:8080/api
```

`bootRun`에는 PostgreSQL 17이 필요하다. 기본값(`localhost:5432`, DB·사용자·비밀번호 모두 `naneozim`)으로 띄우려면:

```bash
docker run -d --name naneozim-pg -p 5432:5432 \
  -e POSTGRES_DB=naneozim -e POSTGRES_USER=naneozim -e POSTGRES_PASSWORD=naneozim \
  postgres:17-alpine
```

다른 DB를 쓰면 `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` 환경 변수로 바꾼다. 이미지(`Dockerfile`)와 배포는 [infra/README.md](../infra/README.md). 아직 구현하지 않은 API는 404 `NOT_FOUND`다(로그인이 없으면 401이 먼저).

### 카카오 로그인 환경 변수

카카오 개발자 콘솔의 앱에서 받는다. 내 계정에 이메일을 표시하려면 카카오 로그인 → 동의항목에서 카카오계정(이메일)을 선택 동의로 설정한다. 이메일 제공에 동의하지 않아도 사용자 ID로 로그인할 수 있다. 기존 세션은 다시 로그인할 때 이메일을 받는다.

| 변수 | 내용 | 기본값 |
|---|---|---|
| `KAKAO_CLIENT_ID` | REST API 키 | 없음 |
| `KAKAO_CLIENT_SECRET` | 카카오 로그인 Client Secret. 콘솔에서 쓰지 않으면 비워 둔다 | 없음 |
| `KAKAO_REDIRECT_URI` | 콘솔에 등록한 Redirect URI. `<사이트 주소>/api/auth/kakao/callback` | `http://localhost:5173/api/auth/kakao/callback` (Vite 프록시) |
| `KAKAO_ADMIN_KEY` | 앱 어드민 키. 회원 탈퇴 때 연결을 끊는 데만 쓴다. 비우면 로그인은 그대로 되고 연결 해제만 실패한다. 실제 연결이 끊기므로 로컬에서는 비워 둔다 | 없음 |

### 로컬 환경 변수

[`.env.example`](.env.example)을 `backend/.env`로 복사해 값을 채운다(`.env`는 커밋하지 않는다). Spring은 이 파일을 자동으로 읽지 않으므로 띄울 때 불러온다.

```bash
set -a; source .env; set +a; ./gradlew bootRun   # 셸
```

IntelliJ는 실행 설정의 Environment variables 옆 'Paths to ".env" files'에 `backend/.env`를 지정한다. 값을 넣지 않으면 위 표의 기본값을 쓴다.

외부 호출은 기본 OFF다. 로컬에서는 `OPENAI_API_KEY`와 `PACKING_MODEL`에 맞춰 아래 Spring 환경 변수를 설정한다. 운영 Compose의 변수명은 [운영 예시](../infra/.env.example)를 따른다.

- `AI_PRICEDMODEL`은 PACKING_MODEL과 같아야 한다. `AI_INPUTUSD`, `AI_OUTPUTUSD`는 이미지 포함 백만 토큰당 상한 단가(USD), `AI_KRWPERUSD`는 적용 환율, `AI_MAXINPUTTOKENS`는 이미지·스키마 포함 모델의 최대 입력 토큰 수다. 평균 사용량으로 설정하면 예약이 부족해질 수 있다. 사진은 이 값으로 예약하고, 글자만 보내는 호출은 보낸 글의 UTF-8 바이트 수(스키마는 두 배)에 1,000을 더해 예약하되 이 값을 넘지 않는다. 모델·요금 변경 시 먼저 끄고 상한을 다시 검증한다.
- `AI_TEXTENABLED`, `AI_PHOTOENABLED`, `AI_DESTINATIONENABLED` 중 필요한 항목만 true로 켠다. 차례로 짐 이름 분석, 사진 분석, 여행지 추천이고 하나를 꺼도 나머지는 그대로다. 운영은 처리방침과 사전 공지 확인 후 OpenAI 직접 주소만 쓴다. 설정 변경 후 재시작한다.

세션 쿠키 `SESSION`과 CSRF 쿠키 `XSRF-TOKEN`은 `Secure`라서 HTTPS나 `localhost`에서만 브라우저가 저장한다.

### 로그인한 세션 만들기 (카카오 없이)

`bootTestRun`은 테스트 설정으로 띄운다: Testcontainers PostgreSQL(Docker만 있으면 된다)과 가짜 카카오. 가짜 카카오는 인가 코드를 그대로 카카오 사용자 ID로 쓴다(숫자가 아니면 카카오 실패).

```bash
./gradlew bootTestRun   # http://localhost:8080/api

# 1) 로그인 시작: SESSION 쿠키를 받고, Location의 state를 꺼낸다
STATE=$(curl -s -c jar -o /dev/null -w '%{redirect_url}' \
  'http://localhost:8080/api/auth/kakao/login?redirect=/' | sed -E 's/.*state=([^&]+).*/\1/')
# 2) 콜백: 코드 1001 = 카카오 사용자 1001로 로그인한다. 세션 ID가 바뀐다
curl -s -b jar -c jar -o /dev/null "http://localhost:8080/api/auth/kakao/callback?code=1001&state=$STATE"
# 3) 로그인한 요청. 바꾸는 요청은 XSRF-TOKEN 쿠키 값을 X-XSRF-TOKEN 헤더로 보낸다
curl -s -b jar -c jar http://localhost:8080/api/me
XSRF=$(awk '$6=="XSRF-TOKEN"{print $7}' jar)
curl -s -b jar -c jar -H "X-XSRF-TOKEN: $XSRF" -H 'Content-Type: application/json' \
  -d '{...}' http://localhost:8080/api/trips
```

다른 사람으로 로그인하려면 다른 쿠키 파일과 다른 코드(예: `code=1002`)를 쓴다.

### 사진 확인과 자주 쓰는 짐 연동 검증

Docker와 Chrome이 필요하다. 아래 세 터미널을 순서대로 실행한다. 첫 번째는 별도 PostgreSQL 컨테이너와 가짜 카카오·AI를 쓴다. 두 번째는 MSW를 끄고 이 서버로만 API를 보낸다.

1. `backend`에서 `./gradlew bootTestRun --args="--packing-scenarios"`를 실행한다. Windows에서는 `.\gradlew.bat`을 쓴다.
2. `frontend`에서 `corepack pnpm install --frozen-lockfile` 후 `corepack pnpm exec vite --host 127.0.0.1 --port 15159 --strictPort --mode packing-scenarios`를 실행한다.
3. `frontend`에서 `corepack pnpm verify:photo t00000000401`을 실행한다. 마지막 인자는 서버 로그의 `QA 45901 / 1` 옆 여행방 ID로 바꾼다.

S30 검토만 확인할 때는 3번에서 `corepack pnpm verify:photo t00000000401 --review`를 실행한다. 합성 PNG만 사용하며 서버의 `--ai.photo-enabled=true` 설정은 검증용 실행기에 들어 있다. 시간 초과와 빈 결과는 브라우저에서 재현하고, 정상 분석은 서버에서 본인 짐과 대조한다. 수량 불일치와 중복 후보의 자동 배정 중단, 수동 지정, 검토를 종료한 뒤 원본 보존을 확인한다.

옵션 없이 실행하면 S31은 360px 화면에서 합성 PNG로 기존 짐만 체크한 뒤 같은 사진으로 신규 짐까지 등록한다. 확정 유지·해제, 검토에서 삭제한 원본 보존, 새로고침 뒤 수량과 위치를 확인한다. 재실행 전 첫 번째 서버를 종료하고 다시 띄워 초기화한다.

같은 서버에서 위 로그인 절차를 `http://127.0.0.1:15159`로 진행하면 다음 자료도 사용할 수 있다. 여행방 번호는 로그의 계정 코드 뒤 순서다.

- S24는 `frontend`에서 `corepack pnpm verify:name t00000000451`을 실행한다. 마지막 인자는 `QA 43801 / 1`의 여행방 ID로 바꾼다. 사진용 가짜 응답으로 이름 분석 형식 오류와 재시도, 수동 무게 저장을 확인하고 보조배터리로 사전 무게·합계·위탁 제한을 확인한다. 전송 허용 전부터 다시 확인하려면 서버를 재시작한다.
- S27에서 44701의 1·2번 방에는 목베개와 필통이 있다. 빈 3번 방에 같은 짐을 넣어 추천을 확인한다. 4번은 집계에서 제외할 DEMO다.
- S29에서 45301의 지난 여행 3번 방에는 목베개와 필통이 중복으로 들어 있다. 친구 45302의 친구모자는 본인 후보에 나오지 않는다. 4번은 DEMO다.

## 운영 SQL

`ops/`에는 개인정보 삭제 요청을 처리할 때 운영자가 psql로 돌리는 스크립트가 있다. 순서와 쓰는 법은 [처리 안내](../docs/plan/privacy-beta.md#삭제-요청-처리-순서)와 각 파일의 머리말에 있고, `ErasureScriptsTest`가 같은 방식으로 돌려 확인한다.

## 코드를 쓸 때

규칙은 [`CLAUDE.md`](CLAUDE.md)에 모아 두었다. 사람과 에이전트가 같이 따른다. 원본은 [협업 컨벤션](../docs/plan/conventions.md), [API 설계](../docs/plan/api.md), [데이터 모델](../docs/plan/data-model.md), [ADR](../docs/decisions/adr/).

## 에이전트로 이슈 작업하기

Claude Code에서 `[BE]` 이슈 번호 하나로 계획부터 PR 초안까지 진행한다. 설계와 이유는 [에이전트 하네스](../docs/plan/agent-harness.md).

```
/be-next           # 다음에 할 이슈 추천 (또는 "다음 할 일 뭐야")
/be-issue 20       # 그 이슈를 계획부터 PR 초안까지 (또는 "#20 해")
```

| 단계 | 스킬 | 하는 일 |
|---|---|---|
| ① | `/be-plan 20` | 이슈와 연결 문서를 읽고 계획. 정하지 않은 것이 있으면 멈추고 묻는다 |
| ② | `/be-tdd` | 브랜치를 만들고 테스트 먼저 구현, `./gradlew check` |
| ③ | `/be-review 20` | 검토 에이전트 2개(명세 / 권한과 동시성)를 동시에 돌리고 고친다(최대 2번) |
| ④ | `/be-verify` | 서버를 띄워 정상·오류 경우를 실제 요청으로 확인 |
| ⑤ | `/be-pr` | PR 초안을 보여 주고 멈춘다. "올려"라고 하면 push와 PR |

- **멈추는 곳:** ①에서 정할 것이 있을 때, ⑤ PR 초안. PR은 사람이 읽고 올린다.
- **단계만 따로:** 직접 짠 코드에 `/be-review`나 `/be-verify`만 돌려도 된다.
- **맡기기:** 흐름 전체를 Orca 워커에 맡길 수 있다("#20 맡겨"). 워커는 ①에서 막히면 묻고, ⑤에서 초안을 보고하고 끝난다. 하위 에이전트로는 맡기지 않는다(검토 에이전트를 못 만든다).
- **이슈 잡기:** 시작할 때 이슈에 나를 할당한다. 다른 사람이 하고 있으면 멈춘다. 직접 시작할 때는 [컨벤션 1장](../docs/plan/conventions.md#1-브랜치)의 명령을 쓴다.
- **자동으로 막는 것:** 이슈를 잡지 않은 브랜치의 코드 수정, `main`에 있는 마이그레이션 수정, `main`에 직접 push, `.env`·비밀 커밋([be-guard.py](../.claude/hooks/be-guard.py)). 포맷(Spotless)은 `./gradlew check`가 본다. 패키지 의존 방향은 자동으로 막지 않으므로 검토에서 본다.

| 파일 | 내용 |
|---|---|
| [`CLAUDE.md`](CLAUDE.md) | 규칙 (백엔드 폴더) |
| [`../.claude/skills/`](../.claude/skills/) | `be-next`, `be-issue`(묶음), `be-plan`, `be-tdd`, `be-review`, `be-verify`, `be-pr` |
| [`../.claude/agents/`](../.claude/agents/) | `be-reviewer-spec`, `be-reviewer-access-concurrency` |
| [`../.claude/hooks/be-guard.py`](../.claude/hooks/be-guard.py) | 막는 규칙. 등록은 [`../.claude/settings.json`](../.claude/settings.json) |

스킬·에이전트·hook은 저장소 루트 `.claude/`에 `be-` 접두어로 둔다. 하위 폴더의 `.claude/`는 그 폴더에서 Claude Code를 열 때만 읽혀서, 루트에서 열거나 Orca 워커로 맡기면 보이지 않기 때문이다.

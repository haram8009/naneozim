# 에이전트 하네스: 백엔드 이슈 작업

**작성일**: 2026-12-09 · **상태**: 확정 (2026-12-09), 만듦. 쓰는 법은 [backend/README](../../backend/README.md#에이전트로-이슈-작업하기) · **근거**: [협업 컨벤션](conventions.md) · [기술 전제](tech-stack.md) · [API 설계](api.md) · [ADR](../decisions/adr/)

`[BE]` 이슈 번호 하나를 받아 PR 초안까지 가는 흐름이다. 규칙 파일 하나와 단계 스킬 다섯 개, 그 스킬들을 순서대로 부르는 묶음 스킬 하나로 만든다. 백엔드용이라 규칙과 쓰는 법은 `backend/`에, 스킬·에이전트·hook은 저장소 루트 `.claude/`에 `be-` 접두어로 둔다(하위 폴더의 `.claude/`는 그 폴더에서 열 때만 읽혀 Orca 워커가 못 찾는다). 프론트는 필요하면 이 문서를 참고해 따로 만든다. 에이전트도 [협업 컨벤션](conventions.md)과 루트 `CLAUDE.md`를 따른다(컨벤션 10장). 이 문서는 그 규칙을 어느 단계에서 지키는지만 적는다.

## 원칙

1. **도구가 잡을 수 있는 규칙은 도구에 둔다.** 패키지 의존 방향(ADR 0007), 포맷, 명세와 다른 응답(계약 검사), 마이그레이션 보호는 테스트와 hook이 막는다. 스킬은 지시문이라 단계를 건너뛸 수 있으므로, 꼭 지켜야 하는 것은 스킬에 맡기지 않는다.
2. **이슈가 작업 지시서다.** `[BE]` 이슈의 스토리, api.md 묶음, 필수 테스트, NT 번호를 따라 읽는다. 이슈에 없는 범위는 만들지 않는다.
3. **정하지 않은 것은 정하지 않는다.** 명세(`backend/openapi.yaml`)를 바꿔야 하거나 log·ADR·data-model에 없는 결정이 필요하면 [결정 대기](../decisions/open.md)에 쓰고 멈춘다. 이미 정한 것과 거기서 바로 따라오는 것은 근거만 적고 묻지 않는다.
4. **PR은 사람이 읽고 올린다.** 하네스는 PR 초안까지 만들고 멈춘다(컨벤션 10장).
5. **규칙은 한 곳에만 쓴다.** 묶음 스킬은 순서와 멈추는 곳만 담고, 각 단계의 내용은 단계 스킬에, 프로젝트 규칙은 `backend/CLAUDE.md`에 둔다.

## 구조

```
backend/CLAUDE.md                     규칙 파일. 백엔드 작업이면 항상 읽힌다
backend/README.md                     쓰는 법
.claude/                              (저장소 루트)
  settings.json   hook 등록
  skills/
    be-next/      다음 할 이슈 추천. /be-next
    be-issue/     묶음. /be-issue <번호>
    be-plan/      ① 계획
    be-tdd/       ② 구현
    be-review/    ③ 검토
    be-verify/    ④ 확인
    be-pr/        ⑤ PR 초안
  agents/
    be-reviewer-spec.md
    be-reviewer-access-concurrency.md
  hooks/
    be-guard.py   막는 규칙
    claim_issue.py    이슈 잡기: 할당하고 브랜치에 연결
    test_claim_issue.py  이슈 잡기와 hook 이슈 검사 테스트
    test_be_guard.py  be-guard 테스트 (python3 -m unittest discover -s .claude/hooks -p 'test_*.py')
```

- `be-next`는 흐름 밖에서 다음에 할 이슈를 고른다. 열린 `[BE]` 이슈, 마일스톤 마감, 선행 관계(ADR 0007), 진행 중인 브랜치와 리뷰 대기 PR을 보고 하나를 추천하고, `/be-issue <번호>`로 이어진다.
- 단계 스킬은 메인 세션에서 돈다. 계획한 맥락을 그대로 구현에 쓰고, 진행이 단계마다 보인다.
- 단계 스킬은 따로도 쓴다. 직접 짠 코드에 `/be-review`나 `/be-verify`만 돌릴 수 있다.
- **검토만 하위 에이전트로 둔다.** 구현한 맥락에서 자기 코드를 보면 같은 실수를 놓치므로, reviewer는 맥락을 새로 시작한다.

## 흐름

```
/be-issue <번호>
    이슈 잡기   나를 할당. 다른 사람이나 내 다른 worktree가 하고 있으면 멈춤 ── 사람
 ① be-plan     이슈 → stories·api.md·ADR·test-scenarios → 계획
 │             PR 400줄을 넘으면 PR 여러 개로 나눈다
 │             정하지 않은 것이 있으면 open.md에 쓰고 멈춤 ── 사람
 ② be-tdd      브랜치 feat/s5-item-api, 필수 테스트·NT부터
 │             자동 검사: 컴파일 · ArchUnit · Spotless · 테스트
 ③ be-review   reviewer 2개 동시 → 지적 검증 → 고침 (최대 2번, 남으면 PR 본문에)
 ④ be-verify   서버를 띄워 실제 요청으로 확인
 ⑤ be-pr       바뀐 내용, 구현 이유, 테스트 결과, 템플릿을 채운 본문
               멈춤 ── 사람이 읽고 "올려" → push, PR, 이슈 체크리스트
```

| 단계 스킬 | 안에서 쓰는 스킬 | 끝난 기준 (다음 단계로 가기 전에 확인) |
|---|---|---|
| `be-plan` | | 바꿀 파일, 구현할 operation, 쓸 테스트와 NT, PR 나누기. 정하지 않은 것 0개 |
| `be-tdd` | `test-driven-development`, `systematic-debugging` | 계획한 테스트가 먼저 실패하고 구현 뒤 통과. 자동 검사 통과 |
| `be-review` | (reviewer 에이전트 2개) | 검증된 지적을 고쳤다. 2번 고쳐도 남은 것은 PR 본문에 적었다 |
| `be-verify` | `verification-before-completion`, `run` | 이슈의 오류 경우(400·401·403·404·409)를 실제 요청으로 확인 |
| `be-pr` | | PR 템플릿 세 칸, `Closes #번호`(마지막 PR만) |

## 검토 에이전트

| 에이전트 | 보는 것 |
|---|---|
| `be-reviewer-spec` | 컨트롤러가 `openapi.yaml`과 [오류 코드](api.md#오류-코드)대로인지, 처음 만든 엔티티의 영어 이름이 GLOSSARY에 있는지 |
| `be-reviewer-access-concurrency` | 권한: 보는 사람 기준 응답(ADR 0004), 남의 개인 짐은 404, 비공개 짐은 합계만. 동시성: `version` 409와 `latest`, 행 잠금, 멱등키, 트랜잭션 경계(컨트롤러에 `@Transactional` 없음). 둘 다 [필수 API 테스트](api.md#필수-api-테스트)가 있는지 |

## 실행하는 두 가지 방법

| 방법 | 어떻게 | 멈추는 곳 |
|---|---|---|
| **같이 하기** | 지금 세션에서 `/be-issue 20` | ①에서 정할 것이 있을 때, ⑤ PR 초안 |
| **맡기기** | 다른 세션 하나에 통째로 맡긴다. Orca 워커(`orchestration` 스킬)나 `claude -p "/be-issue 20"`을 그 이슈의 worktree에서 실행 | 같다. 맡은 세션이 멈추면 결과를 돌려주고, 사람이 답하면 이어서 한다 |

- 맡기기는 **하위 에이전트가 아니라 별도 세션**으로 한다. 하위 에이전트는 다시 하위 에이전트를 만들 수 없어 ③ 검토를 못 돌리기 때문이다.
- 맡겨도 ①에서 정할 것이 없으면 ⑤까지 멈추지 않고 간다. PR은 맡긴 사람이 초안을 읽고 올린다.

## 자동 검사

| 검사 | 막는 것 | 근거 |
|---|---|---|
| ArchUnit 테스트 (#19에서) | 패키지 의존 방향 위반 | ADR 0007 |
| Spotless (#19에서) | 포맷. 처음 적용은 포맷만 담은 커밋으로 | 컨벤션 2·6장 |
| 계약 검사 (`./gradlew check`) | MockMvc 응답(상태 코드, 본문)이 `openapi.yaml`과 다름 | 컨벤션 5장 |
| operation 대조 (`./gradlew check`) | 명세의 operation과 컨트롤러 주소가 다름. 명세만 먼저 더한 것은 `x-not-implemented: true`로 표시하고, 표시가 사실과 다르면 실패 | 컨벤션 5장 |
| hook: 이슈 | 이슈에 연결하지 않은 브랜치와 `main`에서 `frontend/`·`backend/` 편집과 커밋. 연결은 `claim_issue.py <번호> --branch`가 한다. 셸로 고친 파일은 커밋할 때 막고, 브랜치가 없는 상태(rebase 중 등)는 보지 않는다. 로컬 기록만 보고 GitHub는 부르지 않는다 | 컨벤션 1장 |
| hook: 마이그레이션 | `main`에 있는 `V*.sql` 수정 | 컨벤션 7장 |
| hook: 비밀 | `.env`, 키 패턴 커밋 | 컨벤션 9장 |
| hook: 브랜치 | `main`에 직접 push: `main`으로 가는 refspec, 또는 refspec 없이 `main` 브랜치에서 push. 브랜치는 `cd`·`git -C`로 옮긴 폴더에서 본다(다른 worktree에서 일할 때) | 컨벤션 1장 |

## 컨벤션 대응

| 컨벤션 | 하네스에서 |
|---|---|
| 1장 시작하기 전에 이슈 잡기 | `be-issue`에서 할당하고 `be-tdd`에서 브랜치에 연결한다. hook이 막는다 |
| 1장 브랜치 `<종류>/<스토리>-<설명>`, 하루 안에 PR | `be-tdd`에서 이름을 만든다. `be-plan`에서 하루를 넘으면 나눈다 |
| 2장 커밋 형식, 한 커밋에 한 이유 | `backend/CLAUDE.md` |
| 3장 PR 400줄 이하(마이그레이션 데이터 제외) | `be-plan`에서 나누고 `be-pr`에서 다시 센다. 앞 PR은 이슈를 언급만 하고 마지막 PR이 `Closes` |
| 3장 상대 승인 후 머지 | 하네스는 머지하지 않는다 |
| 4장 정할 것은 open.md, 정하면 log | `be-plan`에서 멈춤. 구현 중 정한 것은 같은 PR에서 log와 반영한 문서를 고친다 |
| 8장 필수 기준 테스트, 한국어 이름, `@DisplayName("NT33 …")` | `be-tdd`, 권한·동시성 reviewer |
| 10장 PR은 사람이 읽고 올린다, 설명하지 못하는 코드는 머지하지 않는다 | `be-pr`에서 멈추고, 본문에 구현 이유를 쓴다 |

## 프론트

백엔드와 같은 모양이다. 규칙은 `frontend/CLAUDE.md`, 쓰는 법은 [frontend/README](../../frontend/README.md#에이전트로-이슈-작업하기), 스킬·에이전트·hook은 루트 `.claude/`에 `fe-` 접두어로 둔다. 위 원칙과 흐름, 실행하는 두 방법은 그대로이고 다른 점만 적는다.

```
/fe-issue <번호>
 ① fe-plan     이슈 → stories·flows·figma-map·api.md 화면 지도 → 계획
 │             [확정]이 아닌 화면, 정하지 않은 것이 있으면 open.md에 쓰고 멈춤 ── 사람
 ② fe-tdd      브랜치 feat/s5-item-list, MSW 가짜 응답 → 화면 상태·NT 테스트부터
 │             자동 검사: pnpm check(생성 타입 일치·vue-tsc·lint·prettier·vitest) · build · build-storybook
 ③ fe-review   reviewer 2개 동시 → 지적 검증 → 고침 (최대 2번)
 ④ fe-verify   pnpm dev:mock을 띄워 360px 브라우저로 화면·상태마다 캡처 (짝 BE가 닫혔으면 실제 API로도)
 ⑤ fe-pr       캡처 자리를 둔 본문 → 멈춤 ── 사람이 "올려" → push, 캡처를 pr-assets에, PR
```

| 단계 스킬 | 안에서 쓰는 스킬 | 백엔드와 다른 점 |
|---|---|---|
| `fe-next` | | 선행은 화면 흐름 순서. 짝 [BE] 이슈는 선행이 아니다. flows.md에 `⚠`가 남으면 '화면 대기' |
| `fe-plan` | `figma:figma-design-to-code` (있으면) | 화면이 `[확정]`인지 확인. 계획에 컴포넌트·토큰·가짜 응답을 적는다 |
| `fe-tdd` | `superpowers:test-driven-development`, `superpowers:systematic-debugging`, Vue 스킬 | Vitest + Vue Test Utils + MSW `server.use`. 폴링은 가짜 타이머 |
| `fe-review` | (reviewer 에이전트 2개) | |
| `fe-verify` | `superpowers:verification-before-completion`, 브라우저 도구 | curl 대신 브라우저 캡처. 캡처는 저장소 밖에 두고 작업 브랜치에 커밋하지 않는다 |
| `fe-pr` | | 줄 수에서 잠금 파일·MSW 워커 제외. 캡처는 `pr-assets` 브랜치에 올리고 커밋 고정 raw 주소로 본문에 넣는다 |

`superpowers`, `figma`, Vue 스킬, 브라우저 도구는 저장소가 아닌 각자의 Claude Code에 설치한다. 없으면 단계 스킬이 그 부분을 건너뛰지 않고 멈추거나 '확인 필요'로 남긴다.

| 종류 | 이름 | 하는 일 |
|---|---|---|
| hook | `hooks/fe-guard.mjs` | Node로 돈다. `src/api/schema.d.ts`·`msw/mockServiceWorker.js`·`pnpm-lock.yaml` 직접 편집, `package-lock.json`·`yarn.lock`, npm·yarn 의존성 명령, `frontend/src`의 `.vue`·`.ts`에 색·간격 직접 값(`-[#…]`, `-[13px]`, `#hex`, `rgb()`)을 막는다. 테스트·mocks·`.css`는 보지 않는다 |
| 에이전트 | `fe-reviewer-contract` | 생성 타입 사용, 명세 operation과 호출, `code` 분기·409 `latest`·중복 요청, 5초 폴링, MSW 가짜 응답과 오류 테스트 |
| 에이전트 | `fe-reviewer-ui` | `[확정]` 화면만 구현, 인수 조건과 화면 상태, 디자인 토큰, 해요체·GLOSSARY, 접근성·모바일, 화면 상태 테스트 |

공통 규칙(이슈 잡기, main push, `.env`, 비밀)은 `be-guard.py`가 저장소 전체에 건다.

## 만드는 순서

1. 규칙 파일, 단계 스킬 다섯 개, `be-issue` 묶음, 검토 에이전트 2개, hook을 만들었다(12/09).
2. **#19 기반은 하네스 없이 만든다.** DB, Testcontainers, 오류 처리기, 세션이 있어야 하네스가 테스트와 실제 요청을 돌린다. 이때 ArchUnit, Spotless를 `./gradlew check`에 넣고, backend/README에 로컬 DB와 테스트 세션 만드는 법을 더한다.
3. #20(S5 짐 API)에서 같이 하기로 처음 돌린다. 이슈 두세 개에서 놓친 문제를 단계 스킬과 reviewer 기준에 더한다.
4. 흐름이 안정되면 맡기기로 돌리고, 이슈 여러 개를 worktree마다 동시에 돌린다.

# naneozim

문서가 어디에 있고 무엇을 따르는지는 [docs/README.md](docs/README.md)를 먼저 본다.

## 문서를 쓸 때

- **결정이 나오면 [docs/decisions/log.md](docs/decisions/log.md)에 한 줄 쓴다.** 그 날짜 표에 `항목 | 결정 | 반영한 곳`으로 추가하고, 반영한 문서(stories, prd, test-scenarios, figma-map)는 같은 커밋에서 고친다. 반영한 문서에는 결정을 다시 쓰지 않고, 바뀐 결과만 적는다.
- 프론트 안에서 끝나는 결정(개발 환경, 빌드, CI, 코드 구조)은 [docs/decisions/fe_log.md](docs/decisions/fe_log.md)에 같은 형식으로 쓴다.
- 결정이 바뀌면 log의 옛 줄 끝에 `→ MM/DD에 바뀜`을 붙이고 새 줄을 쓴다. 취소선으로 옛 결정을 문서 곳곳에 남기지 않는다.
- 정하지 못한 것은 [docs/decisions/open.md](docs/decisions/open.md)에 두고, 정하면 지우고 log로 옮긴다.
- 되돌리기 어려운 기술 결정은 `docs/decisions/adr/`에 ADR로 쓰고, log의 ADR 표에 한 줄 추가한다.
- **Figma에서 화면을 추가·수정·이동·삭제하거나 화면 상태와 프로토타입 연결을 바꾸면, 같은 작업에서 [화면설계서](docs/design/figma-map.md)도 반드시 갱신한다.** 개별 프레임 링크, 상태(`[확정]`·`[대기]` 등), 화면에 표시되는 내용과 동작을 Figma와 맞춘다. 사용자 경로가 바뀌면 관련 흐름 문서도 함께 갱신한다. 화면설계서에는 현재 설계를 적는다.
- `/impeccable critique` 기록은 `.impeccable/critique/`에 생기면 `docs/design/critique/`에 복사해 커밋한다. `.impeccable/`의 나머지(mocks, questions)는 작업용이라 커밋하지 않는다.
- 끝난 작업 기록과 백업은 고치지 않고 `docs/archive/`로 옮긴다.
- 새 문서는 docs/의 기존 폴더에 두고 [docs/README.md](docs/README.md) 표에 추가한다.

## 작업을 시작할 때

코드든 문서든 고치기 전에 이슈를 잡는다([컨벤션](docs/plan/conventions.md) 1장). 브랜치를 만들고 `python3 .claude/hooks/claim_issue.py <번호> --branch`를 실행한다. 실패하면 누가 하고 있는지 사람에게 알리고 멈춘다. `--take`는 사람이 넘겨받으라고 했을 때만 쓴다.

## 스킬

상황이 아래에 해당하면 묻지 않고 그 스킬을 먼저 부른다. 이슈 번호로 일하면 묶음 스킬이 단계마다 필요한 스킬을 부르므로([하네스](docs/plan/agent-harness.md)) 이 표는 그 밖의 일에 쓴다.

| 상황 | 스킬 |
|---|---|
| 이슈 번호로 작업 시작 / 다음 할 일 고르기 | `/fe-issue`·`/be-issue` / `/fe-next`·`/be-next` |
| 이슈 없이 새 기능·동작 변경을 시작 | `superpowers:brainstorming` → 정해지면 `superpowers:writing-plans` |
| 기능 구현, 버그 수정 | `superpowers:test-driven-development` |
| 버그, 실패하는 테스트, 예상과 다른 동작 | `superpowers:systematic-debugging` (Vue 반응성·렌더 문제면 `vue-debug-guides:vue-debug-guides`도) |
| Vue SFC·컴포저블 | `vue-best-practices:vue-best-practices`, API 확인은 `vue`. 재사용 컴포저블은 `create-adaptable-composable:create-adaptable-composable` |
| Pinia 스토어 | `vue-pinia-best-practices:vue-pinia-best-practices`, `pinia` |
| 라우터, 가드, 라우트 파라미터 | `vue-router-best-practices:vue-router-best-practices` |
| 프론트 테스트, MSW 목, 가짜 타이머 | `vue-testing-best-practices:vue-testing-best-practices`, `vitest` |
| `vite.config.ts`, 빌드, 플러그인 | `vite` |
| 의존성 추가, pnpm 설정 | `pnpm` |
| Figma 화면을 코드로 옮기기 | `figma:figma-design-to-code` (`get_design_context` 전에 반드시) |
| Figma에 쓰기 | `figma:figma-use` (`use_figma` 전에 반드시) + 화면은 `figma:figma-generate-design`, 컴포넌트·변수는 `figma:figma-generate-library` |
| FigJam 다이어그램 | `figma:figma-generate-diagram` |
| 화면 시안 비평, 다듬기, 디자인 감사 | `impeccable` (`critique` 기록은 위 '문서를 쓸 때' 규칙대로). 움직임·세부 마감은 `emil-design-eng` |
| 접근성 점검 | `accessibility-engineering`, 브라우저에서는 `chrome-devtools-mcp:a11y-debugging` |
| 브라우저로 화면 확인·디버깅 | `browser-testing-with-devtools` (앱 띄우기가 막히면 `run`) |
| 느림, 번들 크기, 쿼리 N+1 | `performance-optimization` |
| 직접 짠 코드 검토 | `/fe-review`·`/be-review` (일반 `code-review`보다 먼저) |
| 받은 리뷰 지적 반영 | `superpowers:receiving-code-review` |
| "됐다·통과" 말하기 전, 커밋 전 | `superpowers:verification-before-completion` |
| PR 초안 | `/fe-pr`·`/be-pr` |
| 서로 기대지 않는 작업이 셋 이상 | `superpowers:dispatching-parallel-agents`, 계획의 작업을 나눠 맡길 때는 `superpowers:subagent-driven-development`. 둘 이하면 직접 한다 |
| 스킬·에이전트 만들기, 고치기 | `superpowers:writing-skills` |

쓰지 않는 것:

- `hallmark`, `taste-skill`, `frontend-design`, `ui-ux-pro-max`: 새 미감을 만드는 랜딩·마케팅용이다. 화면은 Figma `[확정]`과 테마 토큰을 따르므로 사람이 이름으로 부를 때만 쓴다.
- `superpowers:finishing-a-development-branch`, `ship`, `steward`: PR은 사람이 읽고 올린다. `/fe-pr`·`/be-pr` 초안에서 멈춘다.

## 메모리와 위키

- Claude 메모리에는 일하는 방식(Figma 편집 요령, 시안을 두 버전 만들기 등)만 둔다. 제품·화면 결정은 메모리가 아닌 log.md에 쓴다.
- 개인 위키(`~/dev/useAgent/projects/naneozim.md`)는 현재 단계와 다음 할 일만 담고, 결정은 이 저장소를 가리킨다.

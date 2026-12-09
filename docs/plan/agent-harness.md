# 에이전트 하네스: 백엔드 이슈 작업

**작성일**: 2026-12-09 · **상태**: 확정 (2026-12-09), 만들기 전 · **근거**: [협업 컨벤션](conventions.md) · [기술 전제](tech-stack.md) · [API 설계](api.md) · [ADR](../decisions/adr/)

`[BE]` 이슈 번호 하나를 받아 PR 초안까지 가는 에이전트 흐름이다. 백엔드용이라 `backend/` 아래에 둔다. 프론트는 필요하면 이 문서를 참고해 따로 만든다. 에이전트도 [협업 컨벤션](conventions.md)과 루트 `CLAUDE.md`를 따른다(컨벤션 10장). 이 문서는 그 규칙을 흐름의 어느 단계에서 지키는지만 적는다.

## 원칙

1. **도구가 잡을 수 있는 규칙은 도구에 둔다.** 패키지 의존 방향(ADR 0007), 포맷, 생성 코드·마이그레이션 보호는 테스트와 hook이 막는다. 에이전트는 판단이 필요한 일만 한다(컨벤션 머리말과 같다).
2. **이슈가 작업 지시서다.** `[BE]` 이슈의 스토리, api.md 묶음, 필수 테스트, NT 번호를 따라 읽는다. 이슈에 없는 범위는 만들지 않는다.
3. **정하지 않은 것은 정하지 않는다.** 명세(`backend/openapi.yaml`)를 바꿔야 하거나 log·ADR·data-model에 없는 결정이 필요하면 [결정 대기](../decisions/open.md)에 쓰고 멈춘다. 이미 정한 것과 거기서 바로 따라오는 것은 근거만 적고 묻지 않는다.
4. **PR은 사람이 읽고 올린다.** 에이전트는 PR 초안까지 만들고 멈춘다(컨벤션 10장).

## 흐름

```
/issue <번호>
 ① 계획   planner (읽기 전용)
 │   이슈 → stories·api.md·ADR·test-scenarios → 계획
 │   PR 400줄을 넘으면 PR 여러 개로 나눈다
 │   정하지 않은 것이 있으면 open.md에 쓰고 멈춤 ── 사람
 ② 구현   implementer (worktree)
 │   브랜치 feat/s5-item-api, 필수 테스트·NT부터 (TDD)
 │   자동 검사: 컴파일 · ArchUnit · Spotless · 테스트
 ③ 검토   reviewer 2개 동시 (읽기 전용)
 │   명세 · 권한과 동시성
 │   지적을 검증한 뒤 implementer가 고침 (최대 2번, 남으면 PR 본문에)
 ④ 확인   서버를 띄워 실제 요청으로 확인
 ⑤ PR 초안 바뀐 내용, 구현 이유, 테스트 결과, 템플릿을 채운 본문
     멈춤 ── 사람이 읽고 "올려" → push, PR, 이슈 체크리스트
```

| 단계 | 쓰는 스킬 | 끝난 기준 |
|---|---|---|
| ① 계획 | (planner 에이전트) | 바꿀 파일, 구현할 operation, 쓸 테스트와 NT, PR 나누기. 정하지 않은 것 0개 |
| ② 구현 | `test-driven-development`, `systematic-debugging` | 계획한 테스트가 먼저 실패하고 구현 뒤 통과. 자동 검사 통과 |
| ③ 검토 | `code-review` | 검증된 지적을 고쳤다. 2번 고쳐도 남은 것은 PR 본문에 적었다 |
| ④ 확인 | `verification-before-completion`, `run` | 이슈의 오류 경우(400·401·403·404·409)를 실제 요청으로 확인 |
| ⑤ PR 초안 | | PR 템플릿 세 칸, `Closes #번호`(마지막 PR만) |

## 구성 요소

| 무엇 | 어디에 | 하는 일 |
|---|---|---|
| 백엔드 안내 | `backend/CLAUDE.md` | 명세 먼저, ADR 0004·0007, 오류 응답, 404와 403, 테스트 이름. 길게 쓰지 않고 원본 문서로 링크한다 |
| 진입 스킬 | `backend/.claude/skills/issue/` | 위 흐름 ①~⑤와 멈추는 곳 |
| planner | `backend/.claude/agents/` | 읽기만 한다. 계획과 '정하지 않은 것' 목록을 돌려준다 |
| implementer | `backend/.claude/agents/` | worktree에서 구현한다. 생성된 `com.naneozim.openapi` 인터페이스를 구현하고 생성 코드는 고치지 않는다 |
| reviewer · 명세 | `backend/.claude/agents/` | 컨트롤러가 `openapi.yaml`과 [오류 코드](api.md#오류-코드)대로인지, 처음 만든 엔티티의 영어 이름이 GLOSSARY에 있는지 |
| reviewer · 권한과 동시성 | `backend/.claude/agents/` | 권한: 보는 사람 기준 응답(ADR 0004), 남의 개인 짐은 404, 비공개 짐은 합계만. 동시성: `version` 409와 `latest`, 행 잠금, 멱등키, 트랜잭션 경계(컨트롤러에 `@Transactional` 없음). 둘 다 [필수 API 테스트](api.md#필수-api-테스트)가 있는지 본다 |

## 자동 검사

| 검사 | 막는 것 | 근거 |
|---|---|---|
| ArchUnit 테스트 | 패키지 의존 방향 위반 | ADR 0007 |
| Spotless | 포맷. 처음 적용은 포맷만 담은 커밋으로 | 컨벤션 2·6장 |
| hook: 생성 코드 편집 | `build/generated/**` 수정 | 컨벤션 5장 |
| hook: 마이그레이션 | `main`에 있는 `V*.sql` 수정 | 컨벤션 7장 |
| hook: 비밀 | `.env`, 키 패턴 커밋 | 컨벤션 9장 |
| hook: 브랜치 | `main`에 직접 push | 컨벤션 1장 |

## 컨벤션 대응

| 컨벤션 | 하네스에서 |
|---|---|
| 1장 브랜치 `<종류>/<스토리>-<설명>`, 하루 안에 PR | ②에서 이름을 만든다. ①에서 하루를 넘으면 나눈다 |
| 2장 커밋 형식, 한 커밋에 한 이유 | implementer 규칙 |
| 3장 PR 400줄 이하(생성 코드·마이그레이션 데이터 제외) | ①에서 나누고 ⑤에서 다시 센다. 앞 PR은 이슈를 언급만 하고 마지막 PR이 `Closes` |
| 3장 상대 승인 후 머지 | 하네스는 머지하지 않는다 |
| 4장 정할 것은 open.md, 정하면 log | ①에서 멈춤. 구현 중 정한 것은 같은 PR에서 log와 반영한 문서를 고친다 |
| 8장 필수 기준 테스트, 한국어 이름, `@DisplayName("NT33 …")` | implementer 규칙, 권한과 동시성 reviewer |
| 10장 PR은 사람이 읽고 올린다, 설명하지 못하는 코드는 머지하지 않는다 | ⑤에서 멈추고, 본문에 구현 이유를 쓴다 |

## 만드는 순서

1. **#19 기반은 하네스 없이 만든다.** DB, Testcontainers, 오류 처리기, 세션이 있어야 하네스가 테스트를 돌린다. 이때 ArchUnit, Spotless, hook을 같이 넣는다.
2. `backend/CLAUDE.md`와 `/issue` 스킬을 에이전트 하나로 만들고 #20(S5 짐 API)에서 시험한다.
3. reviewer 2개와 검증을 붙인다. 이슈 두세 개에서 놓친 문제를 reviewer 기준에 더한다.
4. 한 이슈씩 돌려 흐름이 안정되면 Orca orchestration으로 이슈 여러 개를 worktree마다 동시에 돌린다. 검토 동시 실행은 Workflow 스크립트로 고정할 수 있다.

하위 폴더의 `.claude/agents/`를 Claude Code가 읽는지는 2단계에서 확인한다. 읽지 않으면 에이전트만 루트 `.claude/agents/`에 `be-` 접두어로 둔다.

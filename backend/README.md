# naneozim backend

Spring Boot 4.1 · Java 21 · Gradle(Kotlin DSL). API 계약은 [`openapi.yaml`](openapi.yaml)이고, 인터페이스와 DTO는 빌드할 때 여기서 생성된다.

## 실행

로컬에 JDK 21이 없어도 Gradle이 받아 온다(foojay).

```bash
./gradlew compileJava   # openapi.yaml → build/generated/openapi 생성 + 컴파일
./gradlew test
./gradlew bootRun       # http://localhost:8080/api
```

지금은 DB 없이 뜨고, 모든 API가 501을 돌려준다(컨트롤러 껍데기). PostgreSQL(Docker), 환경 변수, 로그인한 테스트 세션 만드는 법은 [#19 기반](https://github.com/haram8009/naneozim/issues/19)에서 이 절에 더한다.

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
- **자동으로 막는 것:** 생성 코드 수정, `main`에 있는 마이그레이션 수정, `main`에 직접 push, `.env`·비밀 커밋([be-guard.py](../.claude/hooks/be-guard.py)). 패키지 의존 방향(ArchUnit)과 포맷(Spotless)은 #19에서 `./gradlew check`에 더한다.

| 파일 | 내용 |
|---|---|
| [`CLAUDE.md`](CLAUDE.md) | 규칙 (백엔드 폴더) |
| [`../.claude/skills/`](../.claude/skills/) | `be-next`, `be-issue`(묶음), `be-plan`, `be-tdd`, `be-review`, `be-verify`, `be-pr` |
| [`../.claude/agents/`](../.claude/agents/) | `be-reviewer-spec`, `be-reviewer-access-concurrency` |
| [`../.claude/hooks/be-guard.py`](../.claude/hooks/be-guard.py) | 막는 규칙. 등록은 [`../.claude/settings.json`](../.claude/settings.json) |

스킬·에이전트·hook은 저장소 루트 `.claude/`에 `be-` 접두어로 둔다. 하위 폴더의 `.claude/`는 그 폴더에서 Claude Code를 열 때만 읽혀서, 루트에서 열거나 Orca 워커로 맡기면 보이지 않기 때문이다.

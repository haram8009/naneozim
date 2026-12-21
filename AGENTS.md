# naneozim Codex

@CLAUDE.md

작업을 시작하기 전에 저장소 루트의 [CLAUDE.md](CLAUDE.md)를 직접 열어 전체 지침을 읽고 따른다. 공통 규칙은 `CLAUDE.md`에서만 관리한다.

백엔드 작업에는 [backend/CLAUDE.md](backend/CLAUDE.md), 프론트엔드 작업에는 [frontend/CLAUDE.md](frontend/CLAUDE.md)도 읽고 적용한다.

## Codex에서 실행할 때

- `/be-*`와 `/fe-*`는 같은 이름의 Codex 스킬로 실행한다(예: `/fe-issue 16` → `$fe-issue 16`). 자동 탐색이 안 되면 `.codex/skills/<이름>/SKILL.md`를 직접 읽는다. 리뷰 역할은 [.codex/agents](.codex/agents)에서 찾는다.
- Claude 전용 플러그인은 같은 목적의 Codex 스킬이나 도구로 대체한다. 자동 훅이 실행된다고 가정하지 말고 관련 검사 기준을 직접 확인한다. 실행할 수 없는 검사는 결과에 명시한다.

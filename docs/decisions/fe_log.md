# 프론트 결정 기록

프론트 개발 환경, 빌드, CI, 코드 구조처럼 프론트에서 정한 것을 날짜순으로 모은 곳이다. 쓰는 규칙은 [결정 기록](log.md)과 같다.

- 제품·화면 결정과 백엔드와 함께 정하는 API 계약은 [log.md](log.md)에 쓴다. 여기에는 프론트 안에서 끝나는 결정만 쓴다.
- 새 결정은 해당 날짜 표에 한 줄 추가한다. 날짜 표가 없으면 맨 아래에 만든다.
- 결정이 바뀌면 옛 줄은 지우지 않고 끝에 `→ MM/DD에 바뀜`을 붙이고, 새 날짜 표에 새 줄을 쓴다.
- 되돌리기 어려운 기술 결정은 [ADR](adr/)로 쓰고 log.md의 ADR 표에 한 줄 추가한다.

## 2026-12-10

| 항목 | 결정 | 반영한 곳 |
|---|---|---|
| 생성 API 타입 | `frontend/src/api/schema.d.ts`는 커밋하지 않는다. `pnpm install`(postinstall), `dev`, `type-check`가 `backend/openapi.yaml`에서 매번 생성한다. `api:check`(커밋한 파일과 명세 비교)는 없앤다. 명세를 고친 백엔드 PR이 프론트 폴더까지 고쳐야 했던 문제(PR #46) 때문이다 | `frontend/package.json`, `frontend/.gitignore`, [frontend/README.md](../../frontend/README.md), [conventions.md](../plan/conventions.md) 5장, fe 스킬·에이전트 |
| 명세만 바뀐 PR의 프론트 CI | 건너뛰지 않는다. 그 PR의 명세로 타입을 생성해 타입 검사·테스트·빌드를 돌리므로, 프론트가 쓰는 필드를 지우거나 바꾸면 그 PR에서 실패한다. 일부러 호환되지 않게 바꿀 때는 같은 PR에서 프론트도 고치거나 프론트 담당자와 반영 순서를 맞춘다 | `.github/workflows/frontend.yml`(경로 조건 유지), [frontend/README.md](../../frontend/README.md) |

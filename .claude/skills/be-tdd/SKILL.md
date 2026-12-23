---
name: be-tdd
description: naneozim 백엔드 계획(be-plan 결과)을 테스트 먼저 방식으로 구현한다. 브랜치를 만들고, 필수 API 테스트·NT 테스트를 먼저 실패시킨 뒤 구현해 통과시키고, 자동 검사를 돌린다. /be-issue의 ② 단계이고 따로도 쓴다.
---

# be-tdd: 계획 → 구현

입력: 이 대화의 계획(be-plan). 계획이 없으면 먼저 `be-plan`을 실행한다.

**`test-driven-development` 스킬을 불러 그 규칙대로 진행한다.** 테스트가 예상과 다르게 실패하거나 원인을 모르는 오류가 나면 `systematic-debugging` 스킬로 넘어간다. 아래는 이 프로젝트에서 덧붙는 것만 적는다.

## 시작

```bash
git fetch origin
git switch -c <계획의 브랜치> origin/main
python3 .claude/hooks/claim_issue.py <번호> --branch   # 이슈를 잡고 브랜치에 연결
```

연결하지 않으면 hook이 코드 수정과 커밋을 막는다. 실패하면 이유를 사람에게 알리고 멈춘다(`be-issue`의 '이슈 잡기'). 이미 그 브랜치에 있으면 그대로 이어서 한다. PR을 나눴으면 지금 PR 범위만 구현한다.

## 순서 (operation 하나씩)

1. **테스트 먼저.** 계획한 테스트를 쓴다.
   - Testcontainers PostgreSQL 통합 테스트. 이름은 한국어 결과(`담당자를_동시에_정하면_한_명만_성공한다()`), NT가 있으면 `@DisplayName("NT33 …")`.
   - 정상 경우와 이슈의 오류 경우(400/401/403/404/409)를 모두 쓴다.
   - 동시성 테스트는 요청을 실제로 겹쳐 보낸다(스레드·`CountDownLatch`).
2. **실패 확인.** `./gradlew test --tests '<클래스>'`로 돌려 **기대한 이유로** 실패하는지 본다.
3. **구현.** `backend/CLAUDE.md`의 계약·구조·오류·DB 규칙대로.
   - 컨트롤러·DTO는 손으로 쓴다. 주소와 DTO 이름은 `openapi.yaml`을 따르고, 맞는지는 `IntegrationTest`의 계약 검사가 모든 응답에서 본다. 명세와 다르게 만들어야 하면 멈추고 묻는다(명세 먼저).
   - 구현한 operation에 `x-not-implemented: true`가 붙어 있으면 `openapi.yaml`에서 뗀다. 남기면 operation 대조(`support/OperationCoverage`)가 실패한다. 계약 변경이 아니라 묻지 않는다.
   - 스키마는 새 Flyway 파일로만. `main`에 있는 마이그레이션은 고치지 않는다.
4. **통과 확인.** 같은 테스트, 이어서 `./gradlew test` 전체.
5. **커밋.** `feat(be): …` 한국어 50자 안, 한 커밋에 한 이유.

## 자동 검사

PR 범위를 다 구현하면 한 번에 돌린다. 있는 태스크만 돌린다(#19 기반 전에는 없을 수 있다).

```bash
./gradlew spotlessApply   # 포맷이 바뀌면 따로 커밋: style 변경과 기능 변경을 섞지 않는다
./gradlew check           # 컴파일 · 테스트 · ArchUnit · spotlessCheck
```

## 구현 중 결정이 필요해지면

계획에 없던 결정이 필요하면 멈추고 `be-plan`의 3단계처럼 처리한다. 묻지 않고 정한 것이 있으면, 그것이 log·ADR에서 바로 따라오는 경우뿐이고 근거를 커밋 본문에 적는다. 새로 정한 것은 같은 PR에서 `docs/decisions/log.md`와 반영한 문서를 고친다.

## 끝난 기준

- 계획한 테스트가 모두 있고, 먼저 실패한 것을 확인한 뒤 지금은 통과한다.
- `./gradlew check`가 통과한다.
- 커밋이 컨벤션 형식이고, 포맷 변경이 기능 커밋과 섞여 있지 않다.

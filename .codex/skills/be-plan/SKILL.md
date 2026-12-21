---
name: be-plan
description: naneozim 백엔드 이슈 하나의 구현 계획을 세운다. 이슈와 연결 문서(stories, api.md, ADR, data-model, test-scenarios, log)를 읽고 operation·파일·테스트·PR 나누기를 정하며, 정하지 않은 것이 있으면 멈춘다. $be-issue의 ① 단계이고, "#20 계획 세워"처럼 따로도 쓴다.
---

# be-plan: 이슈 → 계획

저장소 루트의 `AGENTS.md`와 `backend/CLAUDE.md`에서 관련 프로젝트 규칙을 먼저 읽는다. 명령 예시는 Bash 기준이며 현재 셸에 맞게 실행한다.

인자: 이슈 번호(사용자 요청에서 추출). 코드는 쓰지 않는다.

## 1. 이슈 읽기

```bash
gh issue view <번호> --json number,title,body,milestone,labels
```

- `[BE]` 하위 이슈면 본문의 '상위 이슈' 번호도 읽는다. `[FE]`나 스토리 이슈를 받으면 짝 `[BE]` 이슈 번호를 알려 주고 멈춘다.
- 이미 닫힌 이슈면 멈추고 알린다.

## 2. 연결 문서 읽기

이슈 본문의 링크를 따라 해당 부분만 읽는다.

| 문서 | 볼 것 |
|---|---|
| `docs/product/stories.md` | 그 스토리의 인수 조건 |
| `docs/plan/sprint-plan.md` 2장 | 12/18에 만드는 것과 미루는 것 |
| `docs/plan/api.md` | 그 묶음의 표(누가, 요청 → 응답, 오류, 동시성)와 아래 목록, 필수 API 테스트 |
| `backend/openapi.yaml` | 구현할 operation과 스키마. `x-not-implemented: true`가 붙어 있으면 이 PR에서 뗀다(계획의 파일에 적는다) |
| `docs/plan/data-model.md` | 쓰는 테이블, 제약 |
| `docs/product/test-scenarios.md` | 이슈의 NT 번호 |
| `docs/decisions/log.md`, `docs/decisions/adr/` | 그 스토리·묶음 이름으로 찾은 줄 |

그리고 지금 코드에서 이미 있는 것을 확인한다: 해당 컨트롤러, 엔티티, 마이그레이션, 테스트.

## 3. 정하지 않은 것 찾기

구현하려면 알아야 하는데 문서에 없는 것을 적는다. 각 항목마다 **먼저 log, ADR, data-model, api.md, conventions를 찾아본다.** 이미 정했거나 거기서 바로 따라오면 근거만 적고 넘어간다.

정말 정하지 않은 것이 남으면:
1. `docs/decisions/open.md`의 알맞은 절에 한 줄 쓴다.
2. 계획을 끝내지 않고 **멈춘다.** 번호를 붙여 묻고, 항목마다 추천 답을 첫 번째로 둔다.

`openapi.yaml`을 바꿔야 하는 경우도 같다. 프론트와의 계약이라 혼자 바꾸지 않는다.

## 4. 계획 쓰기

```
## 계획: #<번호> <제목>
- 브랜치: feat/s5-item-api   (<종류>/<스토리>-<설명>, 영어 소문자·하이픈)
- operation: POST /trips/{tripId}/items (ItemApi.createItem) …
- 파일: 패키지·계층별 (ADR 0007 방향 확인)
- 마이그레이션: V<다음 번호>__<설명>.sql (있으면)
- 테스트: 필수 API 테스트 이름 · NT 번호 · 오류 경우(400/401/403/404/409)
- PR 나누기: PR마다 범위와 예상 줄 수 (400줄 이하, 마이그레이션 데이터 제외). 앞 PR은 `Refs #<번호>`, 마지막 PR이 `Closes #<번호>`
- 근거만 적고 넘어간 것: 항목 — 근거(log 12/03 …)
```

## 끝난 기준

- 계획의 모든 operation이 `openapi.yaml`에 있다.
- 정하지 않은 것이 0개다. 아니면 멈춰 있다.
- PR마다 400줄 이하로 나뉘어 있다.

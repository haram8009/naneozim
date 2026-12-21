---
name: fe-plan
description: naneozim 프론트 이슈 하나의 구현 계획을 세운다. 이슈와 연결 문서(stories, flows, figma-map, api.md, openapi.yaml, test-scenarios, log)를 읽고 화면·컴포넌트·API 호출·가짜 응답·테스트·PR 나누기를 정하며, 정하지 않은 것이나 확정되지 않은 화면이 있으면 멈춘다. $fe-issue의 ① 단계이고, "FE 16번 계획 세워"처럼 따로도 쓴다.
---

# fe-plan: 이슈 → 계획

저장소 루트의 `AGENTS.md`와 `frontend/CLAUDE.md`에서 관련 프로젝트 규칙을 먼저 읽는다. 명령 예시는 Bash 기준이며 현재 셸에 맞게 실행한다.

인자: 이슈 번호(사용자 요청에서 추출). 코드는 쓰지 않는다.

## 1. 이슈 읽기

```bash
gh issue view <번호> --json number,title,body,milestone,labels
```

- `[FE]` 하위 이슈면 본문의 '상위 이슈'와 '짝 이슈: BE #n'도 읽는다. `[BE]`나 스토리 이슈를 받으면 짝 `[FE]` 이슈 번호를 알려 주고 멈춘다.
- 이미 닫힌 이슈면 멈추고 알린다.
- 짝 [BE] 이슈가 닫혔는지 본다. 닫혔으면 실제 API로도 확인하고(④), 아니면 MSW로만 만든다.

## 2. 연결 문서 읽기

이슈 본문의 링크를 따라 해당 부분만 읽는다.

| 문서 | 볼 것 |
|---|---|
| `docs/product/stories.md` | 그 스토리의 인수 조건과 '화면' 줄 |
| `docs/design/flows.md` | 그 스토리의 경로, 화면마다 `[확정]`인지, `⚠` 단계 |
| `docs/design/figma-map.md` | 화면 프레임 위치, 쓰는 컴포넌트와 variant, 색·크기 변수 |
| `docs/plan/sprint-plan.md` 2장 | 12/18에 만드는 것과 미루는 것 |
| `docs/plan/api.md` | '화면 → API 지도'에서 그 화면의 operation, 오류, 충돌 처리 |
| `backend/openapi.yaml` | 부를 operation과 스키마 (`frontend/src/api/schema.d.ts`에 같은 모양) |
| `docs/product/test-scenarios.md` | 이슈의 NT 번호 |
| `docs/decisions/log.md` | 그 화면·스토리 이름으로 찾은 줄 (늦은 날짜가 이긴다) |

**Figma:** Figma 도구를 쓸 수 있으면 `figma:figma-design-to-code` 스킬을 불러 `[확정]` 프레임마다 디자인 정보(구조, 변수, 컴포넌트)를 읽는다. 쓸 수 없으면 figma-map의 설명으로 계획하고, 그림을 봐야 알 수 있는 것은 계획의 '확인 필요'에 적는다.

그리고 지금 코드에서 이미 있는 것을 확인한다: 라우트(`src/router`), 컴포넌트, 스토어, 컴포저블, `src/mocks/handlers.ts`, `src/assets/main.css`의 토큰, 테스트.

## 3. 정하지 않은 것 찾기

구현하려면 알아야 하는데 문서에 없는 것을 적는다(빈 상태 문구, 오류 화면, 버튼이 잠기는 조건 등). 각 항목마다 **먼저 log, stories, flows, figma-map, api.md, conventions를 찾아본다.** 이미 정했거나 거기서 바로 따라오면 근거만 적고 넘어간다.

정말 정하지 않은 것이 남거나, 구현할 화면이 `[확정]`이 아니면(`⚠`, `[대기]`):
1. `docs/decisions/open.md`의 알맞은 절('화면'이나 '제품')에 한 줄 쓴다.
2. 계획을 끝내지 않고 **멈춘다.** 번호를 붙여 묻고, 항목마다 추천 답을 첫 번째로 둔다.

`backend/openapi.yaml`을 바꿔야 하는 경우(필요한 필드가 없음 등)도 같다. 백엔드와의 계약이라 혼자 바꾸지 않는다.

## 4. 계획 쓰기

```
## 계획: #<번호> <제목>
- 브랜치: feat/s5-item-list   (<종류>/<스토리>-<설명>, 영어 소문자·하이픈)
- 화면: 화면 이름 (Figma node-id, [확정]) → 라우트 경로, 파일 src/pages/…
- 컴포넌트: 다시 쓰는 것 / 새로 만드는 것 (Figma 컴포넌트·variant → props), 각각 *.stories.ts
- 상태: 스토어·컴포저블 (useXxxStore, useXxx), 5초 폴링이 필요한 화면
- API: operation (GET /trips/{tripId}/items) → 쓰는 곳, 오류 code별 처리 (401/403/404/409 latest)
- 가짜 응답: handlers.ts에 더할 operation과 예시 데이터
- 토큰: 새로 필요한 Figma 변수 → @theme 이름
- 테스트: 화면 상태·계산·상호작용 · NT 번호 · 오류 경우
- PR 나누기: PR마다 범위와 예상 줄 수 (400줄 이하, 잠금 파일 제외). 앞 PR은 `Refs #<번호>`, 마지막 PR이 `Closes #<번호>`
- 근거만 적고 넘어간 것: 항목 — 근거(log 12/03 …)
- 확인 필요 (Figma를 못 본 경우): 항목
```

나누기는 보통 **토큰·공용 컴포넌트 → 화면 → 상호작용·오류** 순서가 400줄 안에 들어간다.

## 끝난 기준

- 계획의 모든 operation이 `openapi.yaml`에 있다.
- 구현할 화면이 모두 flows.md에서 `[확정]`이다.
- 정하지 않은 것이 0개다. 아니면 멈춰 있다.
- PR마다 400줄 이하로 나뉘어 있다.

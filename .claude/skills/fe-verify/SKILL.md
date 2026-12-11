---
name: fe-verify
description: naneozim 프론트 변경을 검사와 실제 브라우저로 확인하고 증거(화면 캡처와 표)를 남긴다. 가짜 응답(MSW)으로 화면·상태마다 열어 보고, 짝 백엔드가 있으면 실제 API로도 확인한다. /fe-issue의 ④ 단계이고 따로도 쓴다.
---

# fe-verify: 실제로 확인

**`superpowers:verification-before-completion` 스킬을 불러 그 규칙대로 진행한다.** 확인하지 않은 것을 "된다"고 쓰지 않는다. 앱 띄우는 방법이 막히면 `run` 스킬을 쓴다.

## 1. 검사

`frontend/`에서:

```bash
pnpm check && pnpm build && pnpm build-storybook
```

실패하면 여기서 멈추고 `fe-tdd`로 돌아간다.

## 2. 띄우기

`pnpm dev:mock`을 백그라운드로 띄우고 `http://localhost:5173`이 응답할 때까지 기다린다. 새 컴포넌트가 있으면 `pnpm storybook`(`http://localhost:6006`)도 띄운다.

짝 [BE] 이슈가 닫혔고 로컬 백엔드를 띄울 수 있으면([backend/README](../../../backend/README.md)) `pnpm dev`로 한 번 더 확인한다. 못 띄우면 MSW로만 확인했다고 표에 적는다.

## 3. 브라우저로 보기

브라우저 도구로 연다. 쓸 수 있는 것 중 하나: Playwright MCP(`mcp__plugin_playwright_playwright__*`), Chrome DevTools MCP(`chrome-devtools-mcp:chrome-devtools` 스킬), 내장 브라우저(`anthropic-skills:built-in-browser` 스킬). 어느 것도 없으면 멈추고 알린다. 캡처 없이 "된다"고 쓰지 않는다.

- **폭 360px**(모바일)로 맞춘다. 필요하면 768px도 한 번.
- 이슈에서 구현한 화면마다, 계획의 상태마다(정상, 비어 있음, 권한별 모습) 열고 캡처한다. Storybook 이야기로 여는 편이 쉬운 상태는 Storybook에서 캡처한다.
- 주요 상호작용을 직접 해 본다(추가, 수정, 체크, 시트 열고 닫기). 콘솔 오류와 실패한 `/api` 요청이 없는지 본다.
- 오류 경우(401/403/404/409)는 Vitest에서 `server.use`로 이미 확인했다. 브라우저에서는 토스트·오류 화면 하나 이상을 Storybook이나 테스트용 핸들러로 띄워 모양을 본다.
- Figma 도구를 쓸 수 있으면 같은 프레임의 그림과 나란히 비교한다. 다르면 표의 '비고'에 적고 `fe-tdd`로 돌아갈지 판단한다.
- 접근성: Tab으로 순서대로 이동되는지, 포커스가 보이는지 본다. 쓸 수 있으면 `chrome-devtools-mcp:a11y-debugging`이나 `accessibility-engineering`의 검사를 그 화면에 돌린다.

캡처는 저장소 밖에 둔다: `$TMPDIR/naneozim-verify/<브랜치>/<화면>-<상태>.png`. 작업 브랜치에는 커밋하지 않는다. PR에는 `fe-pr`이 `pr-assets` 브랜치에 올려 붙인다.

## 4. 정리

띄운 서버를 끈다. 증거를 표로 남긴다. 이 표와 캡처 경로는 `fe-pr`의 '확인한 방법'에 들어간다.

```
| 화면 · 상태 | 기대 (근거) | 실제 | 캡처 |
|---|---|---|---|
| 여행방 홈 · 공용 짐 담당 없음 | '가져갈 사람 없음' 빨간 글자 (Figma 969:10401) | 같음 | home-unassigned.png |
| 공용 짐 수정 · 409 | 토스트 '다른 멤버가 먼저 바꿨어요.', 폼이 최신 값 (api.md) | 같음 (MSW) | edit-conflict.png |
```

## 끝난 기준

- `pnpm check`·`pnpm build`·`pnpm build-storybook` 통과 결과가 있다.
- 구현한 화면·상태마다 360px 캡처와 표의 줄이 있다.
- 콘솔 오류가 없고, 기대와 다른 줄이 없다. 있으면 `fe-tdd`로 돌아갔다.

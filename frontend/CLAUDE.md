# frontend

Vue 3 · Vite · TypeScript · Pinia · Tailwind 4 · pnpm. 루트 `CLAUDE.md`와 [협업 컨벤션](../docs/plan/conventions.md)을 함께 따른다. 여기에는 프론트 코드를 쓸 때 매번 필요한 것만 둔다. 이슈 작업 흐름은 [에이전트 하네스](../docs/plan/agent-harness.md#프론트)(`/fe-issue <번호>`)를 따른다.

## 계약

- **`backend/openapi.yaml`이 API 계약이다.** 타입은 `src/api/schema.d.ts`에 생성한다(`pnpm api:generate`, `install`·`dev`·`type-check`가 자동으로 실행). 생성 파일은 커밋하지 않고 고치지 않는다. 요청·응답 타입은 `components['schemas'][…]`·`paths[…]`에서 가져오고 같은 모양을 손으로 다시 정의하지 않는다.
- 명세를 바꿔야 하면 혼자 바꾸지 않는다. 백엔드와의 계약이라 [결정 대기](../docs/decisions/open.md)에 쓰고 묻는다.
- 주소는 `/api/...` 상대 경로. 목록은 `{ items: [...] }`, 날짜 `YYYY-MM-DD`, 금액 원 정수, 무게 `weightG` 그램 정수(화면에서는 짐 하나의 입력·항목 합계는 g, 가방 합계·허용량은 kg).
- 응답은 보는 멤버 기준이다([ADR 0004](../docs/decisions/adr/0004-viewer-scoped-responses.md)). 서버가 주지 않는 값(남의 비공개 짐, 남의 `checked`)을 기대하거나 짜 맞추지 않는다.

## 오류·충돌·새로고침

- 분기는 `code`로만 한다. `message`는 해요체 문장이라 그대로 보여 준다. 목록은 [api.md 오류 코드](../docs/plan/api.md#오류-코드).
- 401 `UNAUTHENTICATED`는 로그인으로. 404는 stories·flows가 정한 화면으로.
- 409 `…_VERSION_CONFLICT`·`SHARED_ITEM_ASSIGNEE_CONFLICT`: 토스트 한 줄, `latest`로 폼·목록을 다시 채운다. 수정 요청에는 받아 둔 `version`을 싣는다.
- 참여처럼 멱등키가 없는 요청은 요청 중 버튼을 잠근다. 여행방 만들기, 지출 등록, 짐 추가는 `Idempotency-Key`를 한 번 만들어 재시도에도 같은 값을 쓴다.
- 보이는 화면이 자기 GET을 5초마다, 화면으로 돌아오면 바로 부른다. 화면을 떠나거나 탭이 숨으면 멈추고, 편집 중인 폼은 덮어쓰지 않는다([ADR 0005](../docs/decisions/adr/0005-polling-before-realtime.md)).

## 화면

- **`[확정]` 화면만 구현한다.** 화면 위치와 상태는 [flows.md](../docs/design/flows.md)·[figma-map.md](../docs/design/figma-map.md). `⚠`·`[대기]` 단계는 만들지 않고 묻는다.
- 색·간격·반경·글자는 Tailwind 테마 토큰만 쓴다. 토큰은 Figma 변수 이름 그대로 `src/assets/main.css`의 `@theme`에 둔다. 임의 값(`-[#…]`, `-[13px]`)과 기본 팔레트(`slate-…`)를 새로 쓰지 않는다.
- Figma에서 컴포넌트인 것(`List/Shared check row` 등)은 코드에서도 컴포넌트 하나로, variant는 props로. 새 컴포넌트는 옆에 `*.stories.ts`를 두고 variant마다 이야기를 둔다.
- 문구는 해요체, 용어는 [GLOSSARY](../GLOSSARY.md). Figma·stories에 문구가 있으면 그대로 쓴다.
- 누르는 것은 `button`·`a`, 이름이 있고, 누르는 영역 44px 이상. 입력에는 `label`. 360px 폭에서 넘치지 않는다.

## 구조와 이름

- `src/pages/` 페이지(테스트는 `src/pages/__tests__/`), `src/components/`는 `atoms/`(요소 하나, 도메인 모름)·`molecules/`(atom 묶음, 도메인 모름)·`organisms/`(도메인·생성 타입·스토어를 앎)로 나누고, 컴포넌트마다 `<kebab-이름>/` 폴더에 `.vue`·이야기·테스트를 같이 둔다. 모양은 cva `variant`·`size` 속성으로, 여러 조각은 `Field`·`FieldLabel`처럼 컴파운드 컴포넌트로([fe_log 12/15](../docs/decisions/fe_log.md)). 그 밖에 `src/stores/`, `src/composables/`, `src/api/`(생성 타입과 호출), `src/mocks/`(MSW).
- 컴포넌트 파일 PascalCase, 컴포저블 `useXxx.ts`, 스토어 `useXxxStore`. 도메인 이름은 GLOSSARY의 영어 이름(`SharedItem`, `assignee` …). `any` 금지.

## 가짜 응답과 테스트

- 새 operation마다 `src/mocks/handlers.ts`에 생성 타입으로(`satisfies`) 정상 응답을 둔다. 오류 경우는 테스트에서 `server.use(...)`로 덮는다. 짝 BE 이슈가 머지되면 그 기능의 가짜 응답은 개발 서버에서 걷어내고 테스트에만 남긴다.
- Vitest + Vue Test Utils. 계산 로직(무게 합계, kg, 'N명, 1명당 N원', 진행률)과 화면 상태(불러오는 중, 비어 있음, 오류, 권한별 모습)를 테스트한다. 클래스 이름 대신 보이는 글자·역할로 찾는다.
- 테스트 이름은 한국어 결과: `it('담당자가 먼저 정해지면 토스트를 띄우고 최신 담당자로 바꾼다')`. NT가 있으면 앞에 붙인다: `it('NT33 …')`.
- 반드시 지킬 기준(비공개 정보 미노출, 담당자 중복, 정산 차액, 지출 중복)에 닿는 화면은 그 경우의 테스트가 있어야 한다. 버그를 고치면 재현 테스트를 같이 넣는다.

## 커밋·PR

- 브랜치 `<종류>/<스토리>-<설명>`(예: `feat/s5-item-list`), 커밋 `feat(fe): …` 한국어 50자 안, 한 커밋에 한 이유. `pnpm format`·`pnpm lint`로 바뀐 것은 따로 커밋한다.
- PR은 400줄 이하(`schema.d.ts`, `pnpm-lock.yaml`, `mockServiceWorker.js` 제외). 본문 '확인한 방법'에 화면 캡처. **PR은 사람이 읽고 올린다.** 에이전트는 초안까지 만들고 멈춘다.
- 의존성은 pnpm으로만(`pnpm add`, `pnpm add -D`). 잠금 파일을 같이 커밋한다.

## 명령 (`frontend/`에서)

```bash
pnpm dev:mock          # MSW 가짜 응답으로 http://localhost:5173
pnpm dev               # 실제 API (localhost:8080 프록시)
pnpm test              # Vitest 한 번
pnpm check             # 생성 타입 일치 · 타입 · 린트 · 포맷 · 테스트
pnpm build && pnpm build-storybook   # CI가 함께 돌린다
pnpm storybook         # http://localhost:6006
```

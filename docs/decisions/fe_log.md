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
| 디자인 토큰 이름 | 색은 Figma 변수 이름의 마지막 부분(`brand/brand-soft` → `bg-brand-soft`, `status/danger` → `text-danger`), 반경은 `radius/md` → `rounded-md`, 글자는 단계 A의 크기(`text-16`)에 굵기를 따로 붙인다(`font-bold`). 간격은 space/1~7이 Tailwind 기본 4px 단위와 같아 `p-1`~`p-7`을, space/8(40px)은 `p-10`을 쓴다. Tailwind 기본 팔레트·반경·글자 크기는 지운다 | `frontend/src/assets/main.css` |
| 글꼴 | Noto Sans KR 400·500·700을 Google Fonts에서 불러온다 → 12/22에 바뀜 | `frontend/index.html` |
| API 호출 | `openapi-fetch`로 생성 타입(`paths`)을 건 호출을 쓰고 `call()`로 본문을 꺼낸다. 실패는 `ApiError(status, code, message, latest)`로 던지고, 오류 형식이 아니거나 네트워크가 끊기면 `INTERNAL_ERROR`와 api.md의 문구를 쓴다 | `frontend/src/api/client.ts` |
| 라우트 | `/`는 화면 없이 `GET /me`로 보낼 곳을 고른다(방 있음 → `/trips/:tripId`, 없음·401 → `/trips/new`). 그 밖의 오류는 서버 message를 토스트로 띄우고 만들기 처음 화면으로 보낸다. 초대는 `/invites/:token`, 모르는 주소는 `/`로 보낸다 | `frontend/src/router/` | → 12/22에 바뀜(401은 `/intro`, 그 밖의 오류는 `/entry-error`)
| 토스트 | 한 번에 하나, 4초. 새 문구가 오면 바꾸고 시간을 다시 센다. 알림 영역(`role="status"`)은 비어 있어도 늘 둔다. 로그인 실패로 돌아온 진입에서는 다른 오류 문구로 덮지 않는다. 폭은 Figma 토스트를 읽기 전까지 Tailwind 기본 `max-w-md`(28rem)로 둔다 | `frontend/src/stores/useToastStore.ts`, `frontend/src/components/AppToast.vue` | → 12/10에 바뀜
| 토스트 (Figma 반영) | Figma Toast 컴포넌트를 따른다: 화면 양옆 16 여백에 폭을 채우고(큰 화면은 `max-w-md`까지), 높이 48, 안쪽 여백 16·14, 반경 md, 2.2초 동안 보이고, 나타날 땐 280ms ease-out으로 8px 올라오며 사라질 땐 180ms. 동작 줄이기 설정이면 움직이지 않는다. 글자는 컴포넌트의 옛 15/22 대신 글자 단계 A의 14 Medium. 아이콘은 성공 알림이 생길 때 체크를 더한다. 한 번에 하나만 보이고 새 문구가 오면 바꾸고 시간을 다시 센다. 알림 영역(`role="status"`)은 비어 있어도 늘 둔다. 로그인 실패로 돌아온 진입에서는 다른 오류 문구로 덮지 않는다 | `frontend/src/stores/useToastStore.ts`, `frontend/src/components/AppToast.vue` |
| 화면 가장자리 (safe area) | 화면이 기기 끝까지 그려지게 하고(`viewport-fit=cover`), 화면 아래·옆에 붙는 것은 홈 막대·노치만큼 더 띄운다(`bottom-safe-6`, `inset-x-safe-4`). safe area가 없는 기기에서는 원래 여백과 같다. 토스트가 먼저 쓴다 | `frontend/index.html`, `frontend/src/assets/main.css`, `frontend/src/components/AppToast.vue` |
| 아래 탭 화면 | 아래 탭이 있는 여행방 화면(홈 `/trips/:tripId`, 내 짐 `…/my-items`, 경비 `…/expenses`)은 `src/layouts/TripLayout.vue` 아래 자식 라우트로 둔다. 탭 높이만큼 본문 아래를 비우고(`pb-safe-22`), 토스트는 탭 위 24에 띄운다(`bottom-safe-28`, 라우트 `meta.tabBar`). safe area 유틸리티는 `bottom-safe-*`·`pb-safe-*`로 숫자를 받는다 | `frontend/src/router/index.ts`, `frontend/src/layouts/`, `frontend/src/App.vue`, `frontend/src/assets/main.css` | → 12/21에 바뀜
| 아이콘 | Figma 아이콘을 SVG 파일(`src/assets/icons/`)로 내보내고, `AppIcon`이 마스크로 글자색에 맞춰 칠한다. 크기는 `size-…`, 색은 `text-…` | `frontend/src/components/AppIcon.vue` |
| 409 `latest` 꺼내기 | `ApiError.latest`(unknown)를 operation마다 `as`로 좁히지 않고 `api/client.ts`의 도우미(`itemConflictLatest(error)`처럼 409 응답 타입을 돌려주는 함수)로 모은다. 짐 수정·공용 짐 수정이 먼저 쓴다 | `frontend/src/api/client.ts`, `MyItemEditView.vue`, `SharedItemEditView.vue` |
| 화면 칸 찾는 테스트 | 화면 안의 칸(section)은 `aria-labelledby` id 대신 역할과 이름(`region` + 제목 글자)으로 찾는다. id 이름을 바꿔도 테스트가 깨지지 않게 하려고서다 | `frontend/src/views/__tests__/` |

## 2026-12-11
| 항목 | 결정 | 반영한 곳 |
|---|---|---|
| 기본 UI 부품 | 여러 화면에 반복되는 버튼·입력 칸·칩은 `src/components/ui/<이름>/`에 shadcn처럼 둔다. 모양 차이는 `class-variance-authority`(cva)의 `variant`·`size` 속성으로 정의한다(`buttonVariants`). 폴더가 접두어 역할을 해서 한 단어 이름(`Button`)을 쓰고, 이 폴더만 `vue/multi-word-component-names`를 끈다. 사용자 정의 토큰(`text-16` 크기와 `text-on-brand` 색)을 같은 종류로 잘못 묶을 수 있어 `tailwind-merge`는 쓰지 않는다 | `frontend/src/components/ui/`, `frontend/eslint.config.ts`, `frontend/package.json`, [frontend/CLAUDE.md](../../frontend/CLAUDE.md) | → 12/15에 바뀜
| 컴파운드 UI 부품 | 여러 조각으로 이뤄진 부품은 부모가 provide/inject로 id·v-model을 나눠 주는 컴파운드 컴포넌트로 만든다. 입력 칸은 `Field`·`FieldLabel`·`FieldInput`·`FieldHint`(이름표가 칸을 가리키고, 안내 글은 칸의 `aria-describedby`로 이어진다), 하나 고르는 칩은 `ChipGroup`·`Chip`(Figma `Forms/Select chip` single)이다. 조각을 부모 밖에 두면 오류를 낸다 | `frontend/src/components/ui/field/`, `frontend/src/components/ui/chip-group/`, [frontend/CLAUDE.md](../../frontend/CLAUDE.md) |
| 좁은 화면 중단점 | Figma 화면 폭 390px를 `@theme`의 `--breakpoint-xs`로 두고, 360px에서 깨지는 곳만 `xs:` 밖(좁을 때)과 안(390 이상)을 나눠 놓는다. Tailwind 기본 중단점(640 이상)으로는 360·390을 가를 수 없다 | `frontend/src/assets/main.css`, `MemberCard.vue` |
| 진행 막대 색 | `ProgressBar`에 `tone="ink"`를 더해 홈 멤버 카드의 가방 남은 정도(Figma Display/Meter tone=bag)를 그린다 | `frontend/src/components/ProgressBar.vue` |
| 기본 UI 부품 고르기 | 같은 날 두 갈래로 만든 기본 부품 중 cva `Button`·컴파운드 `Field`(#99·#100)를 쓴다. `AppButton`·`AppTextField`·`AppSegment`·`BottomCta`(#97·#98)는 쓰지 않는다. 세그먼트는 S18에서 같은 방식의 컴파운드 `Segment`·`SegmentOption`으로 더한다 | `frontend/src/components/ui/`, GitHub #27 |

## 2026-12-12
| 항목 | 결정 | 반영한 곳 |
|---|---|---|
| 짐 수정 화면 재마운트 | 내 짐 수정과 공용 짐 수정에만 라우트 이름·여행방 ID·짐 ID를 키로 써서 대상이 바뀌면 화면을 재마운트한다. `from` 같은 쿼리 변경에는 같은 폼을 유지한다. 같은 방에서 다른 짐을 열 때도 목록을 다시 조회하지만, 대상을 감시하며 폼·삭제 확인·진행 상태를 각각 초기화하는 비용을 줄인다. 저장·삭제를 시작할 때 방 ID와 짐 ID를 함께 고정하고, 이전 화면의 응답은 같은 짐으로 돌아왔더라도 새 편집 화면에 적용하지 않는다 | [#149](https://github.com/haram8009/naneozim/issues/149) · [화면 동작 결정](log.md#2026-12-12) · [편집 대상](../../frontend/src/composables/useItemEditTarget.ts) |

## 2026-12-13
| 항목 | 결정 | 반영한 곳 |
|---|---|---|
| 홈·내 짐 GET 응답 순서 (#152) | A방 → B방 → A방에서 첫 A방 조회의 성공·실패 응답은 #160부터 무시된다. #31에서 5초 갱신을 붙일 때, 같은 방에서 GET이 겹치면 홈의 기존 규칙대로 마지막으로 시작한 조회만 화면과 오류 처리에 반영한다. 홈과 내 짐에서 5초 갱신과 화면 복귀 직후 조회가 겹치면, 먼저 시작한 조회가 늦게 성공하거나 실패해도 최신 표시를 되돌리거나 오류 처리를 실행하지 않는지 함께 검증한다. 화면별 갱신 시점은 [ADR 0005](adr/0005-polling-before-realtime.md)를 따르고, 홈 진입 기록 POST는 [#153](https://github.com/haram8009/naneozim/issues/153)에서 다룬다. | [#31](https://github.com/haram8009/naneozim/issues/31)에서 검증 · [#152](https://github.com/haram8009/naneozim/issues/152) · [#160](https://github.com/haram8009/naneozim/pull/160) · [#164](https://github.com/haram8009/naneozim/pull/164) |
| 5초 새로고침 붙는 화면 | `usePolling`은 홈과 내 짐 목록에만 붙인다(`useTripHome`·`useMyItems`의 `poll`). 같은 응답을 쓰는 짐 추가·수정, 공용 짐 추가·수정, 수하물 허용량은 고치는 내용을 덮지 않게 다시 부르지 않는다. 앞 조회가 끝나지 않았으면 5초 차례는 건너뛴다(탭 복귀 조회는 건너뛰지 않는다). 느린 망에서 새 조회가 매번 앞 조회를 버려 화면이 멈추지 않게 하려고서다 | `frontend/src/composables/usePolling.ts`, `useTripHome.ts`, `useMyItems.ts`, GitHub #31 | → 12/13에 바뀜
| 5초 새로고침 붙는 화면 · 다른 멤버의 짐 | `usePolling`을 홈, 내 짐 목록, 다른 멤버의 짐에 붙인다(log 12/09 '화면별 새로고침'). 다른 멤버의 짐은 처음에 이름을 얻으려고 홈 GET을 함께 부르고, 5초마다는 자기 GET만 다시 부른다. 처음 불러오기가 실패했으면 다음 차례에 홈 GET부터 다시 부른다. 폼 화면은 그대로 다시 부르지 않는다 | `frontend/src/composables/useMemberItems.ts`, GitHub #25 |
| 짐 체크 반영 | 상자를 누르면 그 값으로 바로 보이고, 요청이 끝나면(성공, 409·403·404) 화면의 GET을 다시 불러 맞춘다. 409의 `latest`로 한 줄만 바꾸지 않는 것은 진행률·홈의 챙김 수·멤버 카드처럼 서버가 계산하는 값을 함께 맞추려고서다(홈 담당자 선택과 같다). 다시 불러올 때까지 누른 값을 둬서 5초 새로고침이 되돌리지 않고, 요청 중에 같은 상자를 다시 누르면 무시한다. 그 밖의 실패는 토스트를 띄우고 서버 값으로 돌아간다 | `frontend/src/composables/useItemCheck.ts`, GitHub #31 |
| 홈 공용 짐 체크 뒤 포커스 | 체크하면 줄이 안 챙긴 짐과 '챙긴 짐' 사이를 옮겨 가며 상자가 다시 만들어진다. 포커스를 잃었으면 옮겨 간 상자로, 접힌 '챙긴 짐'으로 들어갔으면 그 버튼으로 옮긴다. 키보드·화면 낭독기 사용자가 목록 맨 앞으로 돌아가지 않게 하려고서다. 누른 직후 한 번만 옮기고, 요청이 실패해 다시 불러온 뒤 줄이 바뀌는 경우는 아직 다루지 않는다 | `frontend/src/components/SharedItemsSection.vue`, GitHub #31 |
| 초대 링크 보내기 | '초대'·'동행자 초대하기'는 브라우저 공유 창(Web Share API)에 '{목적지} 여행 · {날짜}' 한 줄과 링크를 담아 연다. 모바일에서는 공유 창에서 카카오톡과 단톡방을 고른다. 공유 창이 없거나 열 수 없으면 링크를 복사하고 '링크를 복사했어요', 복사도 못 하면 '링크를 복사하지 못했어요. 다시 시도해 주세요.'를 띄운다. 공유 창을 닫으면 아무것도 하지 않는다. 카카오 JS SDK는 쓰지 않는다: 앱 키 배포 설정과 카카오 콘솔 도메인 등록이 필요하고 외부 스크립트를 싣는다. 공유 창과 복사는 누른 순간에만 열리므로 초대 링크는 홈을 열 때 미리 받는다 | `frontend/src/composables/useInviteShare.ts`, GitHub #23 | → 12/23에 바뀜(#708)
| 지연 로딩 화면의 첫 이동 테스트 (#177) | 테스트 준비(`setup.ts`)에서 `views/`·`layouts/` 화면을 모두 불러 변환해 둔 뒤 `vi.resetModules()`로 모듈을 비운다. 제한 시간을 늘리지 않는다. 모듈을 비우지 않으면 테스트 파일의 `vi.mock`(`goToLogin` 등)이 미리 불러 둔 화면에 닿지 않고, MSW 서버도 테스트 파일과 같은 것을 쓰게 비운 뒤에 불러온다 | `frontend/src/__tests__/setup.ts`, GitHub #177 |
| 미리보기 이미지 절대 주소 | `og:image`는 절대 주소여야 하는데 tunnel 도메인이 배포마다 바뀌어 빌드 때 넣지 않는다. `index.html`에 `__ORIGIN__`을 두고 프론트 컨테이너 Nginx가 `sub_filter`로 요청한 scheme·호스트로 바꾼다. scheme은 앞단 Nginx가 넘기는 `X-Forwarded-Proto`를 쓴다. 개발 서버(`pnpm dev`)에서는 바뀌지 않고 그대로 남는다 | `frontend/nginx.conf`, `infra/nginx/default.conf`, `frontend/index.html`, GitHub #212 |
| 글꼴 CSS를 기다리지 않고 그리기 (#213) | Google Fonts CSS는 `rel="preload" as="style"`로 받고 다 받으면 `stylesheet`로 바꾼다(JS가 꺼져 있으면 `<noscript>`의 링크). 느린 망에서 외부 CSS를 다 받을 때까지 입구 화면조차 그리지 못하는 것을 막는다. 받기 전에는 system-ui로 그리고, 받으면 Noto Sans KR로 바뀐다(이미 `display=swap`이라 글꼴 파일을 기다리지 않았다). index.html의 입구 화면 색은 토큰을 쓸 수 없어 값을 직접 적고, 테스트가 `main.css` 토큰과 같은지 본다 → 12/22에 바뀜 | `frontend/index.html`, `frontend/src/__tests__/App.spec.ts`, GitHub #213 |
| MSW 워커 위치 (#217) | `mockServiceWorker.js`를 `public/`에서 `msw/`로 옮겨 운영 빌드에 들어가지 않게 한다. 워커가 화면 전체를 받으려면 사이트 맨 위 주소여야 해서, 개발 서버에서만 Vite 플러그인이 `/mockServiceWorker.js`로 내려 준다. `msw.workerDirectory`도 `msw`다 | `frontend/vite.config.ts`, `frontend/msw/`, GitHub #217 |
| 입력 칸 테두리 굵기 | Figma `Input`의 1.5px 테두리는 `main.css`의 `@utility border-control`로 그린다. 테두리가 아니라 안쪽 그림자(`box-shadow: inset 0 0 0 1.5px`)이고, 색은 `border-control-brand`처럼 테마 색 이름으로 바꾼다. Tailwind 4의 `border-<n>`은 정수 px만 되고 임의 값(`border-[1.5px]`)은 쓰지 않으며, Chrome은 `border-width: 1.5px`도 1px로 그려서다(Chrome 148에서 확인). 고대비 모드(forced-colors)는 그림자를 그리지 않아서, 유틸리티가 그 모드에서만 1px 진짜 테두리를 더하고 칸의 포커스는 `outline-none` 대신 `outline-hidden`을 쓴다. 1.5px인 다른 칸(날짜 칸, 칩, 스테퍼)도 고칠 때 같은 이름과 `outline-hidden`을 쓴다 | `frontend/src/assets/main.css`, `frontend/src/components/ui/field/FieldInput.vue`, GitHub #96 |
| 빨간 확인 버튼과 고정 지출 항목 | `ui/button`에 `danger` variant, `ConfirmSheet`에 그것을 쓰는 `danger` prop, `ui/segment`에 칸을 모두 잠그는 `disabled` prop(지출 있음의 준비 방법), `ExpenseForm`에 항목 칸을 고정·비활성으로 두는 prop을 더한다. 기존 동작은 바꾸지 않는다. 공용 짐 삭제 확인 · 지출 있음('짐과 지출 지우기')과 구매 금액 입력('무엇을 샀나요?')에 쓴다. #96 정리가 먼저 합쳐지면 그 구조에 맞춘다 | GitHub #33, #96 |

## 2026-12-14

| 항목 | 결정 | 반영한 곳 |
|---|---|---|
| 다른 화면에서 지출 상세 열기 | 경비 화면 주소에 `?expense=<id>`를 붙여 연다. 경비 화면은 멤버를 불러온 뒤 그 지출의 상세 시트를 열고 쿼리를 `replace`로 뺀다. 뒤로 가거나 다시 열어도 시트가 다시 뜨지 않게 하려고서다. 닫으면 포커스는 머리글의 '+ 지출'로 간다. 공용 짐 수정의 '경비에서 지출 보기 ›'가 쓴다 | `frontend/src/views/ExpensesView.vue`, GitHub #33 |
| 꾹 누르기 안내 줄 기억 | 한 번 끌어 옮겼으면 기기의 localStorage에 남겨 안내 줄을 다시 띄우지 않는다. 확정 Figma(1127:5098)의 안내 줄은 닫기 버튼 없는 회색 글자 한 줄이라 닫기는 두지 않는다. API에 자리가 없고, 기기를 바꾸면 한 번 더 보이는 정도라 서버에 두지 않는다 | GitHub #165 |

## 2026-12-15

| 항목 | 결정 | 반영한 곳 |
|---|---|---|
| 컴포넌트 폴더 구조 (#96) | `src/components/`를 `atoms/`·`molecules/`·`organisms/`로 나눈다. atoms는 HTML 요소 하나를 감싸고 도메인을 모른다(`Button`, `AppIcon`, `ProgressBar`). molecules는 atom 몇 개를 묶어 입력·표시 하나를 맡고 도메인을 모른다(`Field`, `ChipGroup`, `Segment`, `Stepper`, `PageHeader`, `SwitchRow`, `AppToast`, `DateRangeField`, `ConfirmSheet`). 짐·멤버·지출 같은 도메인을 알거나 생성 타입·스토어를 쓰면 organisms다. 컴포넌트마다 kebab 이름 폴더(`organisms/item-form/`)에 `.vue`·이야기·테스트를 같이 둔다. 모양은 cva `variant`·`size`, 여러 조각은 컴파운드로 만들고 `tailwind-merge`는 쓰지 않는 것은 그대로다. 한 단어 이름은 atoms·molecules에서만 쓴다. Storybook 제목은 `Atoms/…`·`Molecules/…`·`Organisms/…` | `frontend/src/components/`, `frontend/eslint.config.ts`, [frontend/CLAUDE.md](../../frontend/CLAUDE.md), [frontend/README.md](../../frontend/README.md), fe 스킬 |
| 페이지 폴더 이름 | 컨벤션 6장대로 `src/views/`를 `src/pages/`로 바꾼다. 화면 테스트는 `src/pages/__tests__/`에 둔다 | `frontend/src/pages/`, `frontend/src/__tests__/setup.ts`, [frontend/CLAUDE.md](../../frontend/CLAUDE.md), [frontend/README.md](../../frontend/README.md) |
| 기본 컴포넌트 더 뽑기 (#96) | 화면마다 복사한 하단 시트는 컴파운드 molecule `Sheet`로, 체크 상자·라디오·스위치는 atom으로 뽑는다. 여행방 만들기·이름 입력·지출 폼의 입력 칸은 `Field`로 바꾼다. 출시(12/18) 전에 폴더 이동부터 PR을 나눠 한다 | GitHub #96 |
| 글자 칸을 `Field`로 바꿀 때 달라지는 모양 (#96) | 여행방 만들기·이름 입력의 글자 칸은 `Field` 모양을 따른다: 테두리 1.5px, 이름표 `ink-2`, 이름표와 칸 사이 8px. 글자 수(`2/10`)는 `FieldInput`의 `unit`으로 칸 오른쪽에 두어 단위와 같은 16px `ink-2`로 보인다. 이름 중복 오류는 danger 테두리와 빨간 안내 글(`FieldHint error`)만 두고 바깥 번짐(`ring-4`)은 없앤다. 국내·국제는 `Segment`로 바꿔 안 고른 칸도 굵은 `ink-2`로 보이고, 안내 글은 묶음의 설명으로 잇는다. Figma `[확정]` 1122:5542·1122:6435와는 아직 비교하지 못했다 | `frontend/src/pages/TripCreateView.vue`, `frontend/src/pages/InviteNameView.vue`, `frontend/src/components/molecules/field/` |

## 2026-12-21

화면 모양(웹 기둥, 머리글 고정, 아래 탭 높이, 날짜 점 펄스)은 [log 12/21](log.md#2026-12-21)에 있다. 여기는 코드 쪽만 둔다.

| 항목 | 결정 | 반영한 곳 |
|---|---|---|
| 앱 기둥 | 기둥 폭은 `--container-app`(30rem, `max-w-app`), 그림자는 `--shadow-app-column`. 기둥은 `#app`에 두고 `overflow-x: clip`으로 둬야 안쪽 sticky가 산다. 화면에 붙는 것(fixed)은 `inset-x-0 mx-auto max-w-app`으로 기둥 폭에 맞춘다 | `frontend/src/assets/main.css`, `TripTabBar`, `Sheet` |
| 고정 머리글 | 머리글은 `sticky top-0 z-10 h-14 bg-paper`. 시트(z-10)는 DOM에서 뒤에 있어 머리글을 덮는다. 포커스가 머리글 밑에 가리지 않게 `html`에 `scroll-padding-top`(56)을 둔다 | `frontend/src/assets/main.css`, `frontend/src/pages/`, `PageHeader` |
| 아래 탭 여백 | 탭이 약 65가 되어 본문 아래는 `pb-safe-17`, 토스트는 `bottom-safe-22`(탭 위 약 23)로 비운다 | `frontend/src/layouts/TripLayout.vue`, `frontend/src/components/molecules/app-toast/AppToast.vue` |

## 2026-12-22

| 항목 | 결정 | 반영한 곳 |
|---|---|---|
| 글꼴을 앱에서 내린다 (#401) | Noto Sans KR을 `@fontsource-variable/noto-sans-kr`(OFL)로 빌드에 넣어 같은 주소에서 내린다. 로그인이나 처리방침보다 먼저 방문자의 IP가 Google에 가는 것을 없앤다. 가변 글꼴이라 400·500·700을 파일 하나로 쓰고, 글자 범위마다 나뉜 124개 중 화면에 있는 글자의 파일만 받는다. 글꼴 CSS는 `main.ts`에서 따로 받아 입구 화면을 막지 않는다. JS가 꺼져 있으면 system-ui로 보인다 | `frontend/src/main.ts`, `frontend/index.html`, `frontend/src/assets/main.css`, `frontend/.storybook/preview.ts`, `frontend/src/__tests__/selfHostedFont.spec.ts` |

## 2026-12-23

| 항목 | 결정 | 반영한 곳 |
|---|---|---|
| 선택 분석 (#345) | 탭의 sessionStorage에 동의한 프로젝트와 임의 가명만 둔다. SDK 없이 허용한 사건만 전송하고 재시도하지 않는다. Compose가 실행 시 공개 프로젝트 키를 주며 빈 값이면 기능을 끈다 | `frontend/src/utils/betaEvents.ts`, [이벤트 계약](../plan/beta-analytics.md) | → 12/23에 바뀜(탭끼리 나누는 표시)
| 반입 규정 상세의 여는 방식 (R06, #268) | 라우트를 만들지 않고 짐 추가·수정 위에 덮는 전체 화면으로 연다. 뒤로 가기는 화면을 떠나지 않고 상세만 닫는다. 이유: 라우트로 옮기면 입력하던 내용이 사라진다 | `frontend/src/composables/useCarriageDetail.ts` |
| 프론트 결정 기록의 충돌 (#654) | log.md처럼 `merge=union`으로 양쪽 줄을 모두 남긴다. 합친 뒤 겹친 날짜 제목과 중복된 줄을 확인한다 | `.gitattributes` |
| 탭끼리 나누는 동의 표시 (#686) | 가명과 무관한 무작위 표시를 localStorage에 두고, 탭의 sessionStorage에는 프로젝트·가명과 동의할 때의 표시를 둔다. 로그아웃하면 표시를 지우고 BroadcastChannel로 알린다. 이유: 알림만 쓰면 멈췄거나 닫혔다가 복원된 탭이 놓칠 수 있고, 표시만 쓰면 저장소가 막힌 브라우저와 진행 중인 전송에 바로 닿지 않는다. 지우는 방식이라 저장 공간이 가득 차도 되고 로그아웃 뒤 남는 값이 없다 | `frontend/src/utils/betaEvents.ts`, [이벤트 계약](../plan/beta-analytics.md) |

## 2026-12-24

| 항목 | 결정 | 반영한 곳 |
|---|---|---|
| 화면 파일 미리 받기 (#730) | Vite의 `modulePreload`를 끈다. 이유: WebKit은 미리 받기에 실패한 파일을 새로고침해도 다시 요청하지 않아, 끊긴 채 누른 화면이 다시 연결된 뒤에도 열리지 않는다(iOS 26.5 Safari에서 켠 빌드와 끈 빌드를 비교). 대신 화면을 처음 열 때 딸린 파일을 한 단계 늦게 받는다 | `frontend/vite.config.ts` |

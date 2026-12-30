# 나너짐 프론트엔드

Vue 3 + Vite + TypeScript SPA입니다. Vue Router, Pinia, Tailwind CSS 4를 씁니다.
스택은 [기술 전제](../docs/plan/tech-stack.md), 코드 규칙은 [CLAUDE.md](CLAUDE.md)를 따릅니다.

## 실행

pnpm 10.18.3을 사용합니다. `packageManager`에 버전을 고정했습니다.
`pnpm-workspace.yaml`의 `useNodeVersion` 설정으로 pnpm이 Node.js 24.23.0을
준비하고 프로젝트 명령을 실행합니다. `.nvmrc`도 같은 버전입니다.
첫 설치에는 패키지와 Node 런타임 다운로드를 위한 네트워크 연결이 필요합니다.

pnpm이 없는 환경에서는 한 번 설치합니다.

```sh
npm install --global pnpm@10.18.3
```

```sh
cd frontend
pnpm install --frozen-lockfile
pnpm dev
```

기본 주소는 http://localhost:5173 입니다. `/api` 요청은 로컬 Spring 서버
`http://localhost:8080`으로 전달됩니다. 프론트에서는 `/api/...` 상대 경로를 사용하세요.
백엔드 없이 화면을 보려면 `pnpm dev:mock`을 씁니다. 배포 서버에는 SPA 경로 fallback과 `/api` 프록시가 필요합니다.

의존성을 추가할 때는 `pnpm add 패키지명`, 개발 의존성은 `pnpm add -D 패키지명`을
사용합니다. `pnpm-lock.yaml`을 함께 커밋하며 npm 잠금 파일은 사용하지 않습니다.
프로젝트에서 사용하는 Node 버전은 다음 명령으로 확인합니다.

```sh
pnpm node --version
```

## 명령어

| 명령                   | 용도                                           |
| ---------------------- | ---------------------------------------------- |
| `pnpm dev`             | 개발 서버. 실제 API(`localhost:8080`)를 부른다 |
| `pnpm dev:mock`        | 가짜 응답(MSW)으로 띄우는 개발 서버            |
| `pnpm build`           | 타입 검사 및 프로덕션 빌드 (`dist/`)           |
| `pnpm preview`         | 빌드 결과 로컬 확인                            |
| `pnpm check`           | 타입, 린트, 포맷, 테스트 검사                  |
| `pnpm test`            | 단위 테스트 1회 실행                           |
| `pnpm test:unit`       | 테스트 watch 모드                              |
| `pnpm lint`            | 린트 자동 수정                                 |
| `pnpm format`          | 포맷 자동 수정                                 |
| `pnpm api:generate`    | `backend/openapi.yaml`로 API 타입 생성         |
| `pnpm storybook`       | 컴포넌트 예제 (`http://localhost:6006`)        |
| `pnpm build-storybook` | Storybook 정적 빌드 (`storybook-static/`)      |
| `pnpm verify:name`     | 이름 자동 분석을 로컬 연동 검증 서버로 확인    |
| `pnpm verify:photo`    | 사진 확인과 등록을 로컬 연동 검증 서버로 확인  |

`verify:*`를 돌리는 순서는 [백엔드 안내](../backend/README.md#사진-확인과-자주-쓰는-짐-연동-검증)에 있습니다.

[로컬 연동 검증 서버](../backend/README.md)를 `packing-scenarios` 모드로 띄우고 Vite를 실행한 뒤
`node scripts/verify-feedback.mjs`를 실행하면 Chrome에서 합성 의견을 보냅니다.
첫 저장 응답을 끊은 뒤 새로고침해 같은 키로 다시 보내고, 같은 접수 번호와 비워진 초안을 확인합니다.
한 번 실행할 때 테스트 DB에 의견 한 건이 남습니다.

`node scripts/verify-analytics.mjs`는 서버를 따로 띄우지 않고 이용 분석의 송신을 확인합니다. MSW 화면에서
합성 행동을 하고, Chrome이 PostHog 주소를 로컬 가짜 수집 서버로만 찾게 해 실제로는 보내지 않습니다.
사건별 건수와 [집계식](../docs/plan/beta-analytics.md#동의-표본-집계식) 결과를 출력하며 `openssl`이 필요합니다.

## API 타입과 가짜 응답

`backend/openapi.yaml`이 API 계약 원본입니다. `src/api/schema.d.ts`는 이 명세에서 생성하는
파일이라 커밋하지 않고(`.gitignore`) 직접 수정하지도 않습니다. `pnpm install`, `pnpm dev`,
`pnpm type-check`(`check`·`build`에 포함)를 실행할 때마다 `pnpm api:generate`로 다시 만들어지므로
명세가 바뀐 브랜치를 받아도 따로 할 일은 없습니다. 에디터의 타입만 바로 갱신하려면
`pnpm api:generate`를 실행합니다.

CI는 PR에 들어 있는 명세로 타입을 생성해 검사합니다. 그래서 명세만 고친 백엔드 PR도 프론트
CI를 거치고, 프론트가 쓰는 필드를 지우거나 바꾸면 그 PR에서 실패합니다.

현재 `openapi-typescript` 7.13의 peer 범위는 TypeScript 5여서 앱의 TypeScript 6과
설치 경고가 발생합니다. 타입 생성·일치 검사·앱 타입 검사는 통과하지만,
생성기를 업그레이드할 때 공식 지원 범위를 다시 확인해야 합니다.

`pnpm dev:mock`으로 실행하면 MSW가 켜집니다. 일반 `pnpm dev`는 실제 API를 사용합니다.
`.env.example`을 `.env.local`로 복사해 `VITE_API_MOCKING=true`로 설정해도 됩니다.
프로덕션 빌드에서는 MSW를 시작하지 않습니다.

가짜 응답은 `src/mocks/handlers.ts`에 생성 타입으로 둡니다. 기본값은 로그인했지만 아직 여행방에
들어가지 않은 사용자(`GET /api/me`의 `lastTripId: null`)이고, 실제 카카오 로그인 검증을 대신하지 않습니다.
새 API를 쓰면 이 파일에 정상 응답을 더합니다.
모킹 모드에서 정의하지 않은 `/api/` 요청은 오류로 알려 실제 서버로 조용히 넘어가지 않게 합니다.

Vitest에서도 같은 핸들러를 사용합니다. 개별 테스트에서는 `server.use(...)`로
401 등의 응답을 지정할 수 있고, 테스트가 끝나면 기본 응답으로 복원됩니다.
MSW 버전을 올린 뒤에는 `pnpm exec msw init msw --save`로 워커도 갱신합니다. 워커는 운영 빌드에 들어가지 않게 `public/`이 아니라 `msw/`에 두고, 개발 서버만 `/mockServiceWorker.js`로 내려 줍니다(`vite.config.ts`).

## Storybook과 CI

`pnpm storybook`으로 `http://localhost:6006`에서 컴포넌트를 확인합니다.
`Atoms`·`Molecules`·`Organisms`로 묶여 있고 앱과 같은 Tailwind 스타일을 씁니다.
새 예제는 컴포넌트 옆에 `*.stories.ts`로 추가합니다.
`pnpm build-storybook`은 `storybook-static/`에 정적 결과를 만듭니다.

GitHub Actions는 프론트엔드나 API 명세가 바뀐 PR과 main 푸시에서
잠금 파일 기반 설치, `pnpm check`의 검사, 앱 빌드, Storybook 빌드를 실행합니다.
정적 검사·빌드와 테스트 두 묶음을 나눠 동시에 돌립니다.
main에 들어가면 [frontend-deploy](../.github/workflows/frontend-deploy.yml)가 이미지를 만들어 [배포](../infra/README.md#배포)합니다. E2E는 기술 전제에 따라 후속 작업으로 남깁니다.

## 에이전트로 이슈 작업하기

Claude Code에서 `[FE]` 이슈 번호 하나로 계획부터 PR 초안까지 진행합니다.
설계와 이유는 [에이전트 하네스](../docs/plan/agent-harness.md#프론트), 규칙은 [CLAUDE.md](CLAUDE.md)에 있습니다.

```
/fe-next           # 다음에 할 프론트 이슈 추천
/fe-issue 16       # 그 이슈를 계획부터 PR 초안까지
```

| 단계 | 스킬            | 하는 일                                                                      |
| ---- | --------------- | ---------------------------------------------------------------------------- |
| ①    | `/fe-plan 16`   | 이슈·화면·API 문서를 읽고 계획. 확정되지 않은 화면이나 정할 것이 있으면 멈춤 |
| ②    | `/fe-tdd`       | 브랜치를 만들고 가짜 응답과 테스트 먼저 구현, `pnpm check`                   |
| ③    | `/fe-review 16` | 검토 에이전트 2개(API 계약 / 화면)를 동시에 돌리고 고친다(최대 2번)          |
| ④    | `/fe-verify`    | `pnpm dev:mock`을 띄워 360px 브라우저로 화면·상태마다 캡처                   |
| ⑤    | `/fe-pr`        | PR 초안을 보여 주고 멈춘다. "올려"라고 하면 push, 캡처를 `pr-assets`에, PR   |

- **멈추는 곳:** ①에서 정할 것이 있을 때, ⑤ PR 초안. PR은 사람이 읽고 올립니다.
- **단계만 따로:** 직접 짠 코드에 `/fe-review`나 `/fe-verify`만 돌려도 됩니다.
- **이슈 잡기:** 시작할 때 이슈에 나를 할당합니다. 다른 사람이 하고 있으면 멈춥니다. 직접 시작할 때는 [컨벤션 1장](../docs/plan/conventions.md#1-브랜치)의 명령을 씁니다.
- **자동으로 막는 것:** 이슈를 잡지 않은 브랜치의 코드 수정([be-guard.py](../.claude/hooks/be-guard.py)), 생성 타입·MSW 워커·잠금 파일 직접 수정, npm·yarn, 화면 코드의 색·간격 직접 값([fe-guard.mjs](../.claude/hooks/fe-guard.mjs)).
- **각자 설치할 것:** Claude Code 플러그인 `superpowers`(TDD·디버깅·확인), `figma`(화면 읽기),
  브라우저 도구(`playwright`나 `chrome-devtools-mcp`), Vue 스킬(`vuejs-ai/skills`).

## 소스 구조

- `src/pages/`: 페이지 컴포넌트(테스트는 `src/pages/__tests__/`)
- `src/layouts/`: 여행방 탭 화면이 함께 쓰는 틀(`TripLayout.vue`)
- `src/components/`: `atoms/`·`molecules/`·`organisms/`, 컴포넌트마다 폴더에 이야기·테스트를 같이 둔다
- `src/composables/`: 화면이 함께 쓰는 상태와 API 흐름(`useXxx.ts`)
- `src/stores/`: Pinia 스토어(`useToastStore.ts`)
- `src/router/`: 라우팅과 로그인 이동
- `src/api/`: API 클라이언트와 생성 타입(`schema.d.ts`, 커밋하지 않음)
- `src/mocks/`: MSW 가짜 응답
- `src/utils/`: 화면과 무관한 계산과 형식 함수
- `src/assets/main.css`: Figma 변수를 옮긴 Tailwind 테마 토큰과 공통 스타일
- `src/__tests__/`: 앱 전체에 걸친 테스트와 테스트 도우미
- `scripts/`: Chrome으로 흐름을 확인하는 `verify-*.mjs`
- `vite.config.ts`: `@` → `src` 별칭 및 개발 API 프록시

VS Code에서는 Vue - Official 확장을 사용하세요.

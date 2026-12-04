# 나눠, 짐! 프론트엔드

Vue 3 + Vite + TypeScript SPA입니다. Vue Router, Pinia, Tailwind CSS를 연결했습니다.
기존 [기술 전제](../docs/naneozim-tech-stack.md)를 따릅니다.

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
백엔드 없이도 시작 화면은 열립니다. 배포 서버에는 SPA 경로 fallback과 `/api` 프록시가 필요합니다.

의존성을 추가할 때는 `pnpm add 패키지명`, 개발 의존성은 `pnpm add -D 패키지명`을
사용합니다. `pnpm-lock.yaml`을 함께 커밋하며 npm 잠금 파일은 사용하지 않습니다.
프로젝트에서 사용하는 Node 버전은 다음 명령으로 확인합니다.

```sh
pnpm node --version
```

## 명령어

| 명령             | 용도                                 |
| ---------------- | ------------------------------------ |
| `pnpm dev`       | 개발 서버                            |
| `pnpm build`     | 타입 검사 및 프로덕션 빌드 (`dist/`) |
| `pnpm preview`   | 빌드 결과 로컬 확인                  |
| `pnpm check`     | 타입, 린트, 포맷, 테스트 검사        |
| `pnpm test`      | 단위 테스트 1회 실행                 |
| `pnpm test:unit` | 테스트 watch 모드                    |
| `pnpm lint`      | 린트 자동 수정                       |
| `pnpm format`    | 포맷 자동 수정                       |

## 구조

- `src/views/`: 페이지 컴포넌트
- `src/router/`: 라우팅, 현재 `/` 시작 화면
- `src/stores/`: Pinia 스토어를 추가할 위치
- `src/assets/main.css`: Tailwind와 공통 스타일
- `src/__tests__/`: Vitest + Vue Test Utils 테스트
- `vite.config.ts`: `@` → `src` 별칭 및 개발 API 프록시

VS Code에서는 Vue - Official 확장을 사용하세요.
현재 화면은 개발 시작용이며 제품 기능과 Figma 디자인 토큰은 아직 구현하지 않았습니다.
테스트 도구는 `@vue/test-utils` 2.4.x를 사용합니다. 설치 시 개발 의존성의
`js-beautify` 하위 패키지에서 moderate 취약점 4건이 보고되었습니다.
`npm audit fix`로 해결되지 않아 강제 버전 변경은 적용하지 않았습니다.

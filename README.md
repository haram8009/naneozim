<p align="center">
  <img src="docs/design/brand/logo.svg" width="188" alt="나너짐">
</p>

# 나너짐 · naneozim

**친구·가족 2~6명이 여행 짐을 나누고 함께 쓴 돈을 정산하는 모바일 웹 서비스입니다.** 카카오톡으로 초대 링크를 보내면 앱 설치 없이 같은 여행방에서 준비를 시작할 수 있습니다.

[서비스 열기](https://naneozim.duckdns.org/) · [소개 영상 (30초)](https://youtu.be/D_UO48Q1gFo) · [시연 영상 (3분 40초)](https://youtu.be/-88J_c3sfrs) · [발표 자료](docs/presentation/2026-12-24-final.pdf)

[주요 기능](#주요-기능) · [로컬 실행](#로컬-실행) · [프로젝트 문서](docs/README.md)

<p align="center">
  <a href="https://youtu.be/-88J_c3sfrs">
    <img src="docs/presentation/demo.jpg" width="720" alt="오사카 3박 4일 여행으로 보는 나너짐 시연 영상 (3분 40초, 유튜브)">
  </a>
</p>
<p align="center">그림을 누르면 시연 영상이 유튜브에서 열립니다.</p>

## 사용 흐름

> “멀티탭은 누가 가져오지? 내가 샀는데 다른 사람이 가져가면 정산은 어떻게 하지?”

1. **여행방 만들기** — 방장이 여행지와 일정, 숙소 유형을 입력하고 초대 링크를 공유합니다. 동행자는 카카오로 로그인하고 방에서 쓸 이름을 정합니다.
2. **짐 목록 만들기** — 여행지와 출발 시기에 맞는 추천 짐을 고르고, 각자 자주 챙기는 짐을 불러옵니다.
3. **공용 짐 나누기** — 가방에 여유가 있는 멤버가 멀티탭을 맡습니다. 담당자가 미정인 짐도 분담판에서 확인합니다.
4. **출발 준비하기** — 각자 수하물 무게와 반입 검사 결과를 확인하고 챙긴 짐을 체크합니다. 여행방에서 멤버별 진행률을 확인합니다.
5. **정산하기** — 멀티탭을 산 사람이 결제자로 기록됩니다. 세 명이 12,000원을 나눠 내면 각자 부담할 금액은 4,000원입니다.

## 주요 기능

<p align="center">
  <img src="docs/presentation/features.jpg" width="720" alt="핵심 기능 화면: 여행지 맞춤 짐 추천, 공용 짐 자동 분배, 사진으로 짐 체크">
</p>

### 짐 목록과 공개 범위

| 분류 | 누가 챙기나요? | 다른 멤버에게 보이는 정보 |
| --- | --- | --- |
| 공용 짐 · 멀티탭 | 담당자 한 명 | 짐 이름, 담당자, 체크 여부 |
| 필수 짐 · 여권 | 모든 멤버가 각자 | 아직 챙기지 않은 필수 짐 이름 |
| 개인 짐 · 옷 | 본인 | 공개한 짐의 이름과 무게, 비공개 짐의 무게 합계 |

개인 짐은 기본적으로 비공개입니다. 전체 준비 진행률은 함께 보되, 개인 짐별 체크 여부와 반입 검사 결과는 본인만 확인합니다.

### 추천과 사진 체크

- **맞춤 추천** — 여행 조건에 맞는 기본 목록과 추천 짐에서 필요한 것만 선택합니다. 자주 챙기는 짐은 수량, 무게, 위치와 함께 저장해 다음 여행에 다시 씁니다.
- **짐 자동 분석** — 입력한 이름으로 품목과 예상 무게를 찾습니다. 사전에 없는 이름은 텍스트 분석을 허용한 경우 AI가 후보를 제안합니다.
- **사진으로 확인** — 사진에서 인식한 개인 짐을 검토한 뒤 기존 짐을 체크하거나 새 짐으로 등록합니다. 사진은 전송할 때마다 확인을 거칩니다.

AI 분석과 사진 기능은 서버 설정에 따라 제공됩니다. 직접 입력과 체크도 가능합니다.

### 수하물과 공용 짐 분배

- **무게 계산** — 기내·위탁 허용량과 가방 무게를 입력하면 위치별 여유와 초과 무게를 계산합니다. 예상 무게는 직접 수정할 수 있습니다.
- **반입 검사** — 국내선·국제선과 짐을 실을 위치에 따라 반입 규칙을 대조합니다. 근거가 부족하면 ‘확인 필요’로 표시합니다. 탑승 전에는 해당 항공사의 최신 규정을 확인하세요.
- **분배 미리보기** — 멤버별 수하물 여유를 고려해 미정인 공용 짐의 담당자와 위치를 제안합니다. 분배안을 확인하고 ‘이대로 나누기’를 누르면 담당자와 위치가 한 번에 적용됩니다. 짐마다 담당자를 직접 지정할 수도 있습니다.

### 구매 지출과 정산

공용 짐을 **가져가는 담당자**와 **돈을 낸 결제자**를 따로 기록합니다. 식비나 교통비도 지출마다 나눌 사람을 고를 수 있습니다. 정산 화면에서 각자 낸 돈과 부담할 금액, 누가 누구에게 얼마를 보낼지 확인하고 실제 송금은 외부에서 진행합니다.

## 기술 스택

<p align="center">
  <img src="docs/presentation/architecture.jpg" width="720" alt="시스템 구조: 사용자 요청은 Caddy와 Nginx를 거쳐 Vue 프론트엔드와 Spring Boot 백엔드로 나뉘고, 백엔드는 PostgreSQL, 카카오, OpenAI와 연결된다. DB는 Object Storage에 매일 백업한다">
</p>

| 영역 | 사용 기술 | 상세 문서 |
| --- | --- | --- |
| 프론트엔드 | Vue 3, TypeScript, Vite, Pinia, Tailwind CSS 4 | [프론트엔드 가이드](frontend/README.md) |
| 백엔드 | Java 21, Spring Boot 4.1, JPA, PostgreSQL 17, Flyway | [백엔드 가이드](backend/README.md) |
| 인증 · API | 카카오 OAuth, 세션 쿠키, OpenAPI | [API 명세](backend/openapi.yaml) |
| 테스트 | Vitest, Vue Test Utils, MSW, Testcontainers | [테스트 시나리오](docs/product/test-scenarios.md) |
| 배포 | GitHub Actions, Docker Compose, Nginx, Caddy | [배포 가이드](infra/README.md) |

## 로컬 실행

### 프론트엔드만 실행하기

Node.js와 npm이 있는 환경에서 다음 명령을 실행합니다. 모의 API를 사용하므로 실제 카카오 로그인은 검증할 수 없습니다.

```sh
git clone https://github.com/haram8009/naneozim.git
cd naneozim/frontend
npm install --global pnpm@10.18.3
pnpm install --frozen-lockfile
pnpm dev:mock
```

브라우저에서 [localhost:5173](http://localhost:5173)을 엽니다.

### 실제 API 연결하기

1. **데이터베이스** — [백엔드 실행 안내](backend/README.md#실행)에 따라 PostgreSQL 17을 시작합니다. 기본 접속 주소는 `localhost:5432`입니다.
2. **로그인 설정** — [환경 변수 예시](backend/.env.example)를 `backend/.env`로 복사하고 [카카오 로그인 설정](backend/README.md#카카오-로그인-환경-변수)을 채웁니다. 로컬 리다이렉트 주소는 `http://localhost:5173/api/auth/kakao/callback`입니다.
3. **백엔드** — 저장소 루트에서 아래 명령으로 환경 변수를 불러오고 서버를 시작합니다. Bash 기준이며 IntelliJ에서는 실행 설정에 `backend/.env`를 지정할 수 있습니다.

```bash
cd backend
set -a
source .env
set +a
./gradlew bootRun
```

4. **프론트엔드** — 앞서 실행한 모의 서버를 종료하고 `frontend/`에서 `pnpm dev`를 실행합니다. Vite가 `/api` 요청을 `localhost:8080`으로 전달합니다.

### 테스트

| 실행 위치 | 명령 | 검사 항목 |
| --- | --- | --- |
| `frontend/` | `pnpm check` | 타입, 린트, 포맷, 단위 테스트 |
| `backend/` | `./gradlew check` | 포맷, 통합 테스트, API 계약 검사 · Docker 필요 |

## 프로젝트 문서

- **기획** · [제품 소개](PRODUCT.md) · [용어집](GLOSSARY.md) · [사용자 스토리](docs/product/stories.md) · [스마트 짐 관리](docs/product/smart-packing/README.md)
- **설계** · [사용자 흐름도](docs/design/product-flows/branches/) · [데이터 모델](docs/plan/data-model.md) · [API 설계](docs/plan/api.md)
- **협업** · [기여 및 작업 규칙](docs/plan/conventions.md) · [결정 기록](docs/decisions/log.md) · [이슈](https://github.com/haram8009/naneozim/issues) · [마일스톤](https://github.com/haram8009/naneozim/milestones)

**Team RAM ON** · 풀스택 개발자 2명

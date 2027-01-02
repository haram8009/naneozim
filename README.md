<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/design/brand/logo-dark.svg">
    <img src="docs/design/brand/logo.svg" width="188" alt="나너짐">
  </picture>
</p>

<h1 align="center">드라이기는 두 개, 멀티탭은 누가 챙겼지?</h1>

<p align="center">
  나너짐은 친구·가족 2~6명이 <b>여행 짐을 나눠 챙기고 여행비까지 정산하는</b> 모바일 웹 서비스입니다.<br>
  카카오톡으로 받은 링크를 열면 앱 설치 없이 시작할 수 있습니다.
</p>

<p align="center">
  <a href="https://naneozim.duckdns.org/"><img src="docs/design/readme/open.svg" width="220" alt="나너짐 열기"></a><br>
  <sub>🟢 운영 중 · 휴대폰 브라우저에서 카카오 계정으로 시작합니다</sub>
</p>

<p align="center">
  <a href="#어떤-문제를-풀었나요">기술적 문제 해결</a> ·
  <a href="#로컬-실행">로컬 실행</a> ·
  <a href="docs/presentation/2026-12-24-final.pdf">발표 자료</a> ·
  <a href="docs/README.md">프로젝트 문서</a>
</p>

<p align="center">
  <img src="docs/design/readme/demo.webp" width="100%" alt="나너짐 사용 장면. 오사카 여행에 맞는 짐을 추천받아 고르고, 공용 짐을 자동으로 나누고, 가방 사진으로 챙긴 짐을 체크하고, 누가 누구에게 얼마를 보낼지 확인한다.">
</p>

<p align="center"><sub>예시 데이터로 실제 앱 화면을 녹화했습니다.</sub></p>

## 이렇게 씁니다

<table>
  <tr>
    <th width="25%">1. 추천받기</th>
    <th width="25%">2. 나누기</th>
    <th width="25%">3. 챙기기</th>
    <th width="25%">4. 정산하기</th>
  </tr>
  <tr>
    <td align="center"><img src="docs/design/readme/recommend.webp" width="200" alt="오사카 추천 짐에서 패딩, 목도리, 핫팩을 고른 화면"></td>
    <td align="center"><img src="docs/design/readme/distribute.webp" width="200" alt="멀티탭은 시온, 구급상자는 하람, 헤어드라이어는 준호에게 나눈 자동 분배 미리보기 화면"></td>
    <td align="center"><img src="docs/design/readme/photo.webp" width="200" alt="사진에서 셔츠, 니트, 선글라스, 카메라를 찾은 화면"></td>
    <td align="center"><img src="docs/design/readme/settle.webp" width="200" alt="여행 금액과 멤버별 송금 목록이 나온 경비 화면"></td>
  </tr>
  <tr>
    <td valign="top">여행지와 출발 월에 맞는 짐을 추천합니다. 필요한 것만 고릅니다.</td>
    <td valign="top">가방의 남은 무게를 계산해 공용 짐의 담당자를 제안합니다. 직접 정할 수도 있습니다.</td>
    <td valign="top">가방 사진을 올리면 AI가 물건을 찾습니다. 확인한 짐만 체크됩니다.</td>
    <td valign="top">지출을 적으면 누가 누구에게 얼마를 보낼지 계산합니다. 송금은 앱 밖에서 합니다.</td>
  </tr>
</table>

## 단톡방과 무엇이 다른가요?

| 여행 전에 겪는 일 | 나너짐에서는 |
| --- | --- |
| “멀티탭 누가 가져와?”를 다시 묻는다 | 공용 짐마다 **담당자가 한 명** 보입니다 |
| 누구 가방에 자리가 있는지 모른다 | 멤버별 **기내·위탁 한도**에 맞춰 나눕니다 |
| 보조배터리를 부쳐도 되는지 따로 찾는다 | 짐과 위치, 노선에 따라 **반입 가능 여부**를 알려 줍니다 |
| 내 짐까지 공개하기는 싫다 | 개인 짐은 **기본 비공개**이고, 다른 멤버에게는 무게 합계만 보입니다 |
| 영수증을 모아 따로 계산한다 | 공용 짐을 산 돈이 **정산에 바로** 들어갑니다 |

<details>
<summary><b>누구에게 무엇이 보이는지 자세히 보기</b></summary>

| 분류 | 누가 챙기나요? | 다른 멤버에게 보이는 정보 |
| --- | --- | --- |
| 공용 짐 · 멀티탭 | 담당자 한 명 | 짐 이름, 담당자, 체크 여부 |
| 필수 짐 · 여권 | 모든 멤버가 각자 | 아직 챙기지 않은 필수 짐 이름 |
| 개인 짐 · 옷 | 본인 | 공개한 짐의 이름과 무게, 비공개 짐의 무게 합계 |

준비 진행률은 모두 함께 봅니다. 개인 짐별 체크 여부와 반입 검사 결과는 본인만 봅니다.

</details>

> [!NOTE]
> 예상 무게는 직접 고칠 수 있습니다. 반입 규칙의 근거가 부족하면 ‘확인 필요’로 표시하니, 탑승 전에 항공사의 최신 규정을 확인하세요. 사진은 전송할 때마다 확인을 거치며, AI 기능 없이 직접 입력하고 체크할 수도 있습니다.

## 어떻게 만들었나요?

### 시스템 아키텍처

서버 한 대에서 Docker Compose로 운영합니다. 화면(`/`)과 API(`/api`)는 Nginx가 나누고, 카카오와 OpenAI는 백엔드만 호출합니다.

<p align="center">
  <img src="docs/design/readme/architecture.webp" width="100%" alt="시스템 아키텍처. 사용자 요청은 Caddy와 Nginx를 거쳐 Vue 프론트엔드와 Spring Boot 백엔드로 나뉜다. 백엔드는 PostgreSQL, 카카오, OpenAI와 연결되고 DB는 Object Storage에 매일 백업한다.">
</p>

| 영역 | 사용 기술 | 상세 문서 |
| --- | --- | --- |
| 프론트엔드 | Vue 3, TypeScript, Vite, Pinia, Tailwind CSS 4 | [프론트엔드 가이드](frontend/README.md) |
| 백엔드 | Java 21, Spring Boot 4.1, JPA, PostgreSQL 17, Flyway | [백엔드 가이드](backend/README.md) |
| 인증 · API | 카카오 OAuth, 세션 쿠키, OpenAPI | [API 명세](backend/openapi.yaml) |
| 테스트 | Vitest, Vue Test Utils, MSW, Testcontainers | [테스트 시나리오](docs/product/test-scenarios.md) |
| 배포 | GitHub Actions, Docker Compose, Nginx, Caddy | [배포 가이드](infra/README.md) |

### 배포와 모니터링

`main`에 병합하면 바뀐 쪽만 테스트하고 배포합니다. 배포에 실패하면 이전 버전으로 되돌리고, 10분마다 운영 상태를 확인해 문제가 생기면 Discord로 알립니다.

<p align="center">
  <img src="docs/design/readme/deployment.webp" width="100%" alt="배포와 모니터링. GitHub에 병합하면 GitHub Actions가 테스트와 이미지 빌드를 하고 GHCR을 거쳐 OCI 서버의 서비스를 교체한다. 서버 타이머가 10분마다 운영 감시를 실행하고 장애와 배포 실패는 Discord로 알린다. 테스트를 뺀 배포 시간은 프론트 1분 10초, 백엔드 2분 30초다.">
</p>

## 어떤 문제를 풀었나요?

### 1. 수하물 한도에 맞춰 짐 나누기: 40건 중 35건을 3초 안에 판정

**누가 무엇을 들어야 한도를 넘지 않을까요?** 짐이 늘면 나누는 경우의 수가 빠르게 커집니다. 범용 최적화 엔진과 직접 만든 탐색을 같은 조건으로 비교해 더 빨리 답을 찾은 쪽을 골랐습니다.

<table>
  <tr>
    <td width="50%"><img src="docs/design/readme/split-preview.webp" width="100%" alt="자동 분배 미리보기. 시온은 멀티탭, 하람은 구급상자, 준호는 헤어드라이어를 맡고 각자 늘어나는 무게가 나온 앱 화면"></td>
    <td width="50%"><img src="docs/design/readme/split-compare.webp" width="100%" alt="40건 중 3초 안에 판정한 수. 범용 엔진 CP-SAT는 17건, 직접 만든 Java 탐색은 35건"></td>
  </tr>
  <tr>
    <td valign="top"><b>가방에 맞춰 나눕니다</b><br>맡길 사람이 적은 짐부터, 무거운 순서로 정합니다.</td>
    <td valign="top"><b>직접 만든 탐색을 골랐습니다</b><br>6명이 공용 짐 20개를 나누는 조건으로 비교했습니다.</td>
  </tr>
</table>

Java 탐색도 40건 중 5건은 3초 안에 답을 찾지 못했습니다. 이때는 나누기를 적용하지 않습니다.

[비교 과정과 측정 조건](docs/decisions/adr/0010-distribution-engine.md)

### 2. 비공개 짐 보호: 다른 사람에게는 무게 합계만 조회

**숨긴 짐이 정말 안 보일까요?** 화면에서만 가리면 서버 응답을 열어 봤을 때 짐 이름이 드러납니다. 그래서 다른 사람의 비공개 짐은 이름을 아예 읽지 않고, DB에서 무게 합계만 가져옵니다.

<table>
  <tr>
    <td width="50%"><img src="docs/design/readme/private-mine.webp" width="100%" alt="내 짐 화면. 개인 짐으로 삼각대, 속옷, 영양제가 모두 보인다"></td>
    <td width="50%"><img src="docs/design/readme/private-friend.webp" width="100%" alt="친구가 보는 화면. 공개한 삼각대만 이름이 보이고 나머지는 비공개 개인 짐 합계 0.5kg으로 보인다"></td>
  </tr>
  <tr>
    <td valign="top"><b>내가 볼 때</b><br>내 짐은 이름과 무게가 모두 보입니다.</td>
    <td valign="top"><b>친구가 볼 때</b><br>공개한 삼각대만 이름이 보이고, 나머지는 무게만 더해집니다.</td>
  </tr>
</table>

[이 방식을 고른 이유](docs/decisions/adr/0004-viewer-scoped-responses.md)

### 더 보기

<details>
<summary><b>동시 요청 교착 해결: 동시에 보낸 120건 모두 성공</b></summary>

**두 사람이 동시에 저장하면 어떻게 될까요?** 한 사람은 필수 짐을 추가하고 다른 사람은 지출을 등록할 때, 두 요청이 서로를 기다리다 한쪽이 실패했습니다.

<table>
  <tr>
    <td width="50%"><img src="docs/design/readme/deadlock-before.webp" width="100%" alt="고치기 전. 필수 짐 추가는 여행방을, 지출 등록은 멤버를 사용하면서 서로 상대가 쓰는 데이터를 기다린다."></td>
    <td width="50%"><img src="docs/design/readme/deadlock-after.webp" width="100%" alt="고친 뒤. 필수 짐 추가가 여행방과 멤버를 먼저 사용하고, 지출 등록은 앞 요청이 끝나면 시작한다."></td>
  </tr>
  <tr>
    <td valign="top"><b>고치기 전: 서로 기다리다 실패</b><br>두 요청이 데이터를 반대 순서로 잠갔습니다.</td>
    <td valign="top"><b>고친 뒤: 차례대로 처리</b><br>둘 다 여행방부터 잠그게 순서를 맞췄습니다.</td>
  </tr>
</table>

테스트로 문제를 재현해 고친 뒤, 두 요청을 60건씩 동시에 보내 모두 성공하는 것을 확인했습니다.

[원인 재현과 수정 내용 (#475)](https://github.com/haram8009/naneozim/pull/475)

</details>

<details>
<summary><b>AI 결과 검증: 비슷한 품목 찾기 200번 중 197번 정답</b></summary>

**AI가 틀리면 어떻게 할까요?** AI는 제안만 하고, 결정은 사용자와 서버가 합니다. 짐 이름에 ‘배터리’라고만 적으면 이렇게 진행됩니다.

<table>
  <tr>
    <td width="50%"><img src="docs/design/readme/ai-suggest.webp" width="100%" alt="어떤 배터리인가요? 보조배터리와 잘 모르겠어요 중에서 고르고 이 품목으로 확인을 누르는 앱 화면"></td>
    <td width="50%"><img src="docs/design/readme/ai-check.webp" width="100%" alt="어디에 넣나요? 위탁은 고를 수 없고, 기내를 고르자 1인 2개, 160Wh 이하라는 반입 규칙이 나온 앱 화면"></td>
  </tr>
  <tr>
    <td valign="top"><b>1. AI가 묻고, 사용자가 고릅니다</b><br>AI가 찾은 후보가 아니면 ‘잘 모르겠어요’를 고릅니다.</td>
    <td valign="top"><b>2. 서버가 반입 규칙을 확인합니다</b><br>보조배터리는 부칠 수 없어 ‘위탁’이 막힙니다.</td>
  </tr>
</table>

헷갈리기 쉬운 이름 20개를 10번씩 시험했습니다. 놓친 3번은 모두 ‘스프레이’였고, 틀린 품목 대신 빈 답을 냈습니다. 사진 인식의 정확도는 아직 측정하지 않았습니다.

[평가 방법과 결과](docs/plan/ai-catalog-eval.md)

</details>

## 누가 만들었나요?

**Team RAM ON** · 두 사람 모두 프론트엔드와 백엔드를 함께 개발했습니다.

<table>
  <tr>
    <td align="center" width="50%"><a href="https://github.com/haram8009"><img src="https://github.com/haram8009.png?size=160" width="80" alt=""><br><b>하람</b></a><br>풀스택 · 인프라</td>
    <td align="center" width="50%"><a href="https://github.com/Sionparadox"><img src="https://github.com/Sionparadox.png?size=160" width="80" alt=""><br><b>시온</b></a><br>풀스택</td>
  </tr>
</table>

## 로컬 실행

프론트엔드만 띄우면 계정이나 DB 없이 모의 데이터로 화면을 볼 수 있습니다.

<details>
<summary><b>프론트엔드만 실행하기</b></summary>

Node.js와 npm이 있는 환경에서 다음 명령을 실행합니다. 모의 API를 사용하므로 실제 카카오 로그인은 검증할 수 없습니다.

```sh
git clone https://github.com/haram8009/naneozim.git
cd naneozim/frontend
npm install --global pnpm@10.18.3
pnpm install --frozen-lockfile
pnpm dev:mock
```

브라우저에서 [localhost:5173](http://localhost:5173)을 엽니다.

</details>

<details>
<summary><b>실제 API 연결하기</b></summary>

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

</details>

<details>
<summary><b>테스트</b></summary>

| 실행 위치 | 명령 | 검사 항목 |
| --- | --- | --- |
| `frontend/` | `pnpm check` | 타입, 린트, 포맷, 단위 테스트 |
| `backend/` | `./gradlew check` | 포맷, 통합 테스트, API 계약 검사 · Docker 필요 |

</details>

## 프로젝트 문서

- **기획** · [제품 소개](PRODUCT.md) · [용어집](GLOSSARY.md) · [사용자 스토리](docs/product/stories.md) · [스마트 짐 관리](docs/product/smart-packing/README.md)
- **설계** · [사용자 흐름도](docs/design/product-flows/branches/) · [데이터 모델](docs/plan/data-model.md) · [API 설계](docs/plan/api.md)
- **협업** · [기여 및 작업 규칙](docs/plan/conventions.md) · [결정 기록](docs/decisions/log.md) · [이슈](https://github.com/haram8009/naneozim/issues) · [마일스톤](https://github.com/haram8009/naneozim/milestones)
- **발표** · [발표 자료](docs/presentation/2026-12-24-final.pdf) · [소개 영상 (30초)](https://youtu.be/D_UO48Q1gFo) · [시연 영상 (3분 40초)](https://youtu.be/-88J_c3sfrs)

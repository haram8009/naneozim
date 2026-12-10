# naneozim

**나눠, 짐!** 2~6명이 함께 가는 여행에서 공용 짐을 빠짐없이 나누고, 각자 짐을 챙기고, 함께 쓴 돈을 정산하는 웹앱.

방에 모여 → 짐 목록을 만들고 → 확정하고 → 직접 나누고 → 챙기고 → 함께 쓴 돈을 정산한다. 첫 출시는 2026-12-18.

## 폴더

| 폴더 | 내용 |
|---|---|
| [`backend/`](backend/) | Spring Boot 4.1 · Java 21. API 계약 [`openapi.yaml`](backend/openapi.yaml). 실행과 에이전트 작업은 [backend/README](backend/README.md) |
| `frontend/` | Vue 3 · Vite · TypeScript (예정) |
| [`docs/`](docs/) | 기획, 결정, 설계 문서. 무엇이 어디에 있는지는 [docs/README](docs/README.md) |

## 먼저 볼 것

- [PRODUCT.md](PRODUCT.md): 무엇을 왜 만드나, 누가 쓰나
- [GLOSSARY.md](GLOSSARY.md): 용어 (공용 짐, 구매 지출, 반입 검사 …)
- [협업 컨벤션](docs/plan/conventions.md): 브랜치, 커밋, PR, API·코드 규칙
- [결정 기록](docs/decisions/log.md): 정한 것
- [예외 분기를 포함한 발표용 플로우 SVG](docs/design/product-flows/branches/)
- 할 일과 진행: [마일스톤](https://github.com/haram8009/naneozim/milestones) · [이슈](https://github.com/haram8009/naneozim/issues)

## 스택

Spring Boot 4.1 · Java 21 · JPA · PostgreSQL 17 · Vue 3 · Tailwind · 카카오 로그인 · SSAFY EC2 Docker Compose. 자세한 것은 [기술 전제](docs/plan/tech-stack.md).

팀 RAM ON (풀스택 2명).

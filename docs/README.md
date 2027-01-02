# naneozim 문서 안내

무엇이 어디에 있는지, 문서끼리 다를 때 무엇을 따르는지 정리한 곳이다. 문서를 새로 만들거나 옮기면 이 표도 고친다.

## 어디에 무엇이 있나

| 알고 싶은 것 | 문서 |
|---|---|
| 스마트 짐 관리 확정 화면 v1.1 | [74개 화면과 동작·제품 정책 차이](product/smart-packing/figma-screens.md) |
| 스마트 짐 관리 v1.1 (구현됨, 실기기·통합 검증 남음) | [PRD](product/smart-packing/README.md) · [세부 기능 명세](product/smart-packing/spec.md) · [인수 조건 추적표](product/smart-packing/acceptance-map.md) · [기술 설계](plan/smart-packing/architecture.md) · [스토리·일정](plan/smart-packing/README.md) · [GitHub 추적](plan/smart-packing/issues.md) · [기존 이슈 영향 분석](plan/smart-packing/legacy-issues.md) · 개발 전 검토 기록: [기능 검토](product/smart-packing/review.md), [API·저장 구조 대조](product/smart-packing/contract-review.md), [화면 대조](product/smart-packing/figma-review.md) |
| 무엇을 왜 만드나, 누가 쓰나 | [PRODUCT.md](../PRODUCT.md) |
| 용어 (공용 짐, 구매 지출, 반입 검사 …) | [GLOSSARY.md](../GLOSSARY.md) |
| 완성본 베타 기획·실행 순서 | [기획](product/beta-plan.md) · [일정과 공개 체크리스트](plan/beta-roadmap.md) · [실행 작업표](plan/beta-wbs.md) · [개발 진행판](https://github.com/haram8009/naneozim/issues/359) |
| 베타 참여자와 운영자 자료 | [화면 흐름](design/beta-flows.md) · [첫 방문 시안](design/prototypes/beta-entry.html) · [진행표](product/beta-scenarios.md) · [안내·설문·인터뷰](product/beta-survey.md) |
| 베타 기술 검증 | [분석과 지표](plan/beta-analytics.md) · [환경·복구](plan/beta-infrastructure.md) · [앱인토스 실험](plan/apps-in-toss.md) |
| 기능 목록과 12/18 범위 | [product/prd.md](product/prd.md) |
| 기능별 인수 조건 (S1~S22) | [product/stories.md](product/stories.md) |
| 1차 전체 목표 유스케이스와 역할 | [전체 다이어그램](product/use-cases.svg) · [PlantUML 원본](product/use-cases.puml) |
| 발표용 유스케이스 SVG | [여행방과 참여](product/use-cases/room.svg) · [짐 목록과 수하물](product/use-cases/packing.svg) · [공용 짐 분배와 출발 준비](product/use-cases/departure.svg) · [구매 지출과 정산](product/use-cases/expenses.svg) |
| 12/18 테스트 시나리오 | [product/test-scenarios.md](product/test-scenarios.md) |
| 일정과 가용량 | [plan/sprint-plan.md](plan/sprint-plan.md) |
| AI 여행지 맞춤 짐 추천과 개발 공수 | [기획](product/ai-packing-proposal.md) · [설계](plan/ai-packing.md) · [설계 검토](plan/ai-packing-review.md) · [작업표와 일정](plan/ai-packing-wbs.md) · [미리 만들 여행지](plan/ai-destinations.md) · [미리 만든 여행지 태그 검토 표](plan/ai-destination-tags.md) · [여행지 태그 검토 규칙](plan/ai-destination-review.md) · [이름 매칭 평가셋](plan/ai-catalog-eval.md) · [품목과 별칭 대조](plan/ai-alias-audit.md) · [반입 규칙 출처 검토](plan/ai-carriage-sources.md) · [자동 분배 시나리오](plan/ai-distribution-scenarios.md) |
| AI 일정 추출 검증 (12/20 범위에서 뺌, 참고) | [JSON 스키마](plan/packing-intent.schema.json) · [개발용 사례](plan/packing-intent.cases.jsonl) |
| 공용 짐 자동 분배와 자연어 조건 | [시온·하람 분배 예시와 적용 기준](product/ai-distribution-proposal.md) |
| 공용 짐 자동 분배의 설계 허점과 계산 규칙 | [분배 설계 검토](plan/ai-integrated-wbs.md) (작업표는 위 작업표와 일정) |
| 12/18 출시 작업 분해와 간트 차트 | [계획 문서](plan/wbs-gantt.md) · [엑셀](plan/wbs-gantt.xlsx) |
| 할 일과 진행 상황 | [GitHub 마일스톤](https://github.com/haram8009/naneozim/milestones)·이슈 (규칙은 conventions 4장) |
| 스택, 백엔드 원칙, 분담 | [plan/tech-stack.md](plan/tech-stack.md) |
| 브랜치, 커밋, PR, API·코드 규칙 | [plan/conventions.md](plan/conventions.md) |
| 에이전트로 이슈 작업하기 (하네스, 백엔드·프론트) | 설계 [plan/agent-harness.md](plan/agent-harness.md) · 쓰는 법 [backend/README.md](../backend/README.md), [frontend/README.md](../frontend/README.md) |
| 베타 개인정보 처리 항목·보관 기준과 삭제 요청 절차 | [plan/privacy-beta.md](plan/privacy-beta.md) |
| 회원 탈퇴 때 지우는 것과 구현 (12/23 공개) | [plan/withdrawal.md](plan/withdrawal.md) |
| 테이블, 제약, ERD | [plan/data-model.md](plan/data-model.md) |
| API 엔드포인트, 권한, 오류 코드 | [plan/api.md](plan/api.md) |
| API 계약 (OpenAPI 명세) | [backend/openapi.yaml](../backend/openapi.yaml) |
| 배포 (compose, 서버 준비, 배포·로그 명령) | [infra/README.md](../infra/README.md) |
| **정한 것 (제품·화면)** | [decisions/log.md](decisions/log.md) |
| 정한 것 (프론트 개발 환경·빌드·CI) | [decisions/fe_log.md](decisions/fe_log.md) |
| **아직 정하지 않은 것** | [decisions/open.md](decisions/open.md) |
| 되돌리기 어려운 기술 결정 | [decisions/adr/](decisions/adr/) |
| 자동 분배 엔진 비교와 측정 결과 | [ADR 0010](decisions/adr/0010-distribution-engine.md) |
| 화면별 Figma 프레임·상태·표시와 동작 | [화면 설계 목록](design/figma-map.md) |
| 12/18 화면 흐름과 빈 단계 | [design/flows.md](design/flows.md) |
| 12/18 이후를 포함한 전체 사용자 흐름과 Figma 작업 목록 | [design/full-user-flows.md](design/full-user-flows.md) |
| 제품 전체 목표 흐름 발표용 SVG | [여행방과 참여](design/product-flows/room.svg) · [짐 목록과 수하물](design/product-flows/packing.svg) · [공용 짐 분배와 출발 준비](design/product-flows/departure.svg) · [구매 지출과 정산](design/product-flows/expenses.svg) |
| 예외 분기를 표시한 발표용 SVG | [모아보기](design/product-flows/branches/) · [여행방과 참여](design/product-flows/branches/room-branches.svg) · [짐 목록과 수하물](design/product-flows/branches/packing-branches.svg) · [공용 짐 분배와 출발 준비](design/product-flows/branches/departure-branches.svg) · [구매 지출과 정산](design/product-flows/branches/expenses-branches.svg) |
| 화면 점검 기록 | [design/critique/](design/critique/) |
| S24 품목 사전 검색 · 확정 | [모바일 시안](design/prototypes/catalog-search.html) · [디자인 검토](design/critique/2026-12-23T07-03-07Z__docs-design-prototypes-catalog-search-html.md) |
| 프로토타입 | [design/prototypes/](design/prototypes/) |
| 로고·앱 아이콘·파비콘·링크 미리보기 이미지 파일 | [design/brand/](design/brand/) |
| 최종 발표 자료와 영상 (2026-12-24, 발표 당시 기록) | [발표 자료](presentation/2026-12-24-final.pdf) · [소개 영상](https://youtu.be/D_UO48Q1gFo) · [시연 영상](https://youtu.be/-88J_c3sfrs) |
| 저장소 README에 쓰는 화면 녹화와 그림 | [design/readme/](design/readme/) |
| 지난 분석·백업 (읽기만) | [archive/](archive/) |

`PRODUCT.md`와 `GLOSSARY.md`는 impeccable·domain-modeling 스킬이 저장소 루트에서 찾으므로 루트에 둔다.

## 다를 때 따르는 순서

1. **용어**는 GLOSSARY.md
2. **정한 것**은 decisions/log.md (같은 항목이 여러 줄이면 날짜가 늦은 줄)
3. **동작의 세부**는 stories.md의 인수 조건, **범위**는 prd.md 8장과 sprint-plan.md
4. archive/의 문서는 당시 기록이라 따르지 않는다

## 문서 규칙

- 결정은 decisions/log.md에만 적는다. 다른 문서에는 결정 내용을 다시 쓰지 않고 링크만 건다.
- 기획 문서(prd, stories, test-scenarios)는 결정을 **반영한 결과**만 담는다. '언제 왜 바뀌었는지'는 log에 있다.
- 지나간 작업 기록은 고치지 않고 archive/로 옮긴다.
- 새 문서는 위 폴더 중 하나에 두고 이 표에 한 줄 추가한다. 파일 이름에 `naneozim-`을 붙이지 않는다.

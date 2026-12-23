# 완성본 베타 실행 계획

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 첫 외부 모의팀부터 AI 추천·이름 매칭·반입 검사·자동 분배와 기존 협업·정산을 모두 쓸 수 있는 버전을 제공한다.

**Architecture:** Vue 웹과 Spring API를 같은 주소에서 운영하고 PostgreSQL을 원본으로 유지한다. 외부 모델은 제안만 만들며, 반입 판정과 담당·위치 계산은 서버가 한다. 검증 환경과 토스 실험은 운영에서 격리한다.

**Tech Stack:** Vue 3, Vite, TypeScript, Pinia, pnpm, Vitest/MSW, Spring Boot 4.1, Java 21, PostgreSQL 17, Flyway, OCI arm64, Docker Compose.

**Spec:** [베타 기획](../product/beta-plan.md) · [AI 작업표](ai-packing-wbs.md) · [분배 규칙 2·4장](ai-integrated-wbs.md) · [일정·공개 체크리스트](beta-roadmap.md)

## Global Constraints

- 2~6명. A는 화면·검토 데이터, B는 API·인프라. 시간표는 두 사람의 작업량을 따로 계산한다. 번호는 실행 순서상의 묶음이다. 기존 이슈의 작은 작업별로 테스트·검토·커밋하고 PR은 400줄 이내로 나눈다.
- [결정 대기](../decisions/open.md)의 API·보관·AI 예산·분배 저장 정책과 신규 Figma 화면은 해당 구현 전에 합의한다. 아래 새 경로·타입·기간은 계약 제안이다. 기존 명세를 임의로 변경하지 않는다.
- 360px, 44px, 5초 화면 갱신, 현재 멤버 기준 응답. 자동 배정은 능동 참여에서 제외한다. 수동 복구만 되는 상태에서 베타를 열지 않는다.
- 시작할 때 최신 main·열린 PR·이슈와 아래 기준점을 비교한다. 이미 병합된 작업은 재구현하지 않고 통과 증거를 확인한다. 자동화 결과와 실제 기기 결과를 구분한다.

## Review Focus

1. 이름을 바꾼 뒤 이전 요청이 도착하면 현재 입력을 유지한다(N1).
2. 편집 중인 품목은 원래 수량을 한 번 빼고 비공개 짐은 합계에만 넣는다(R2).
3. 미리보기 이후 동료가 체크하면 부분 적용 없이 충돌을 알린다(D3).
4. 초대 URL에서 분석을 거부하거나 철회하면 외부 전송이 없어야 한다(W3).
5. Sheets 저장 직후 프로세스가 중단돼도 같은 행이 두 번 생기지 않는다(W6).

## 이슈와 파일 읽는 법

2026-12-22 기준 `4af7aa0`까지 대조했다. [진행판 #359](https://github.com/haram8009/naneozim/issues/359)에서 상태를 관리한다. #261은 닫혔고 #262의 T14는 연결된 화면에서 실기기 증거를 확인한다. #324의 N02와 #327의 D02 시나리오 10건을 재사용한다. [N01](ai-catalog-eval.md), [R02](ai-alias-audit.md), [R04](ai-carriage-sources.md) 산출물은 기존 파일을 검토한다.

각 제목·선행·파일·인수 검사를 이슈 초안으로 쓴다. #번호가 있으면 해당 이슈의 체크리스트에 대응하고, 신규 작업은 등록 전 중복부터 검색한다. 파일 앞 +는 신설, db/는 backend/src/main/resources/db/migration/이다. Java 코드는 backend/src/main/java/com/naneozim/, 테스트는 backend/src/test/java/com/naneozim/ 기준이다. 웹은 frontend/src/ 기준, infra·docs·backend·frontend·.github는 저장소 기준이다. 마이그레이션은 병합 직전 다음 빈 번호를 쓴다. 새 저장 테이블도 같은 규칙을 따른다.

각 묶음은 아래 5단계를 **작은 산출물마다** 반복한다. 검증 명령은 해당 디렉터리에서 실행한다. pnpm은 frontend, Gradle은 backend, bash는 저장소 루트 기준이다. 웹 명령은 해당 spec 파일명을 사용하며 중복이면 경로를 지정한다. 단언은 테스트 픽스처에서 비교할 값이며 예상 실패 이유가 환경 문제이면 먼저 환경을 복구한다. 기존 동작의 재검증은 실패를 억지로 만들지 않는다. 새 기능·수정은 구현 전에 실패를 본다.

### I1 · 검증 서버 격리

선행·관련 #333 · #67 · #205 · A 0 / B 1.5인일

파일 `infra/docker-compose.yml` · `infra/deploy/release.sh` · `+infra/tests/test-staging.sh`

- [ ] test_isolation — `[ "$stage_volume" != "$prod_volume" ] && [ "$stage_origin" != "$prod_origin" ]`
- [ ] `bash infra/tests/test-staging.sh`로 첫 결과를 기록한다.
- [ ] Compose 프로젝트·볼륨·이미지 태그·포트·환경 파일을 나눈다. 별도 HTTPS, PUBLIC_ORIGIN, 카카오 콜백, 세션, 테스트용 분석 키를 검증하고 합성 데이터로만 초기화한다. 같은 OCI에서 메모리 부족 시 별도 호스트로 분리한다.
- [ ] 같은 검사 통과와 위 인수 조건을 확인하고 결과를 이슈 초안에 붙인다.
- [ ] 변경 파일만 검토·커밋한다. `git commit -m "feat: 검증 서버 격리"`

### W1 · 소개·개인정보·베타 진입

선행·관련 #334 #335 #336 · I1 · #14 · A 2 / B 0.5인일

파일 `router/enterSite.ts` · `pages/PrivacyView.vue` · `+pages/IntroView.vue` · `+pages/EntryErrorView.vue` · `pages/TripMenuView.vue` · `+pages/__tests__/BetaEntry.spec.ts`

- [ ] 초대는 소개를 건너뛰고 로그인 전 삭제 연락처를 연다 — `expect(router.currentRoute.value.path).toBe('/privacy')`
- [ ] `pnpm test BetaEntry.spec.ts`로 첫 결과를 기록한다.
- [ ] 확정 화면으로 신규 방문 소개·베타 표시·미완성 메뉴 숨김을 구현한다. 기존 방 복귀와 초대 우선. 처리자·보관 기간·모의 데이터 정리일·삭제 연락처·외부 사본 삭제 담당을 확정해 공개한다.
- [ ] 같은 검사 통과와 위 인수 조건을 확인하고 결과를 이슈 초안에 붙인다.
- [ ] 변경 파일만 검토·커밋한다. `git commit -m "feat: 소개·개인정보·베타 진입"`

### T1 · 검토 여행지 적재

- [x] #311 종료. #362의 `V14__destination_profile_seed.sql`과 후속 `V15__destination_profile_seed_v2.sql`을 그대로 사용한다.
- [ ] T3에서 `./gradlew test --tests '*DestinationSeedMigrationTest'`와 검토 여행지의 모델 호출 0건을 확인한다.

### T2 · 계절별 태그 일관성

- [x] #318 종료. #366의 상시·월별 태그 분리와 #372의 날씨 태그 결정을 적용한다.
- [ ] T3에서 `./gradlew test --tests '*DestinationTagsTest'`와 신규·캐시 경로를 확인한다. 유료 재호출은 예산 승인 범위에서만 한다.

### T3 · 추천·참여 실기기 통합

선행·관련 I1 T1 T2 · #260 #262 #329 · A 1 / B 1인일

파일 `pages/TripCreateView.vue` · `composables/useInitialItems.ts` · `pages/__tests__/InitialItemsSheet.spec.ts`

- [ ] 방 전환 뒤 늦은 추천을 버린다 — `expect(wrapper.text()).not.toContain('이전 방 전용 물품')`
- [ ] `pnpm test InitialItemsSheet.spec.ts`로 첫 결과를 기록한다.
- [ ] 기존 T14 재사용. 두 계정으로 선택 미룸→내 짐 재노출→저장 1회 확인. T15에서 검토·미등록·재사용·NONE·OFF와 4초/8초 지연을 구분하고 실패에도 방 생성·참여가 된다. 지연·호출 비용과 서버 중단 절차를 남긴다.
- [ ] 같은 검사 통과와 위 인수 조건을 확인하고 결과를 이슈 초안에 붙인다.
- [ ] 변경 파일만 검토·커밋한다. `git commit -m "feat: 추천·참여 실기기 통합"`

### C1 · 짐 분류 고정

선행·관련 #282 · #3 · A 1 / B 1인일

파일 `pages/MyItemEditView.vue` · `item/application/ItemUpdater.java` · `item/ItemUpdateApiTest.java`

- [ ] 분류_변경을_거부해도_두_멤버의_체크는_유지된다 — `assertThat(afterStates).isEqualTo(beforeStates)`
- [ ] `./gradlew test --tests '*ItemUpdateApiTest'`로 첫 결과를 기록한다.
- [ ] PATCH의 category 생략과 동일 값은 허용하고 변경은 400 INVALID_INPUT으로 거부한다. 추가 시 선택은 유지하고 수정의 전환 UI만 걷는다. MyItemEditView.spec.ts에서 기존 분류의 수정과 권한별 삭제를 확인한다.
- [ ] 같은 검사 통과와 위 인수 조건을 확인하고 결과를 이슈 초안에 붙인다.
- [ ] 변경 파일만 검토·커밋한다. `git commit -m "feat: 짐 분류 고정"`

### N1 · 품목 후보 선택과 취소

선행·관련 T3 C1 · #265 · #369 · #379 · A 1.5 / B 0인일

파일 `pages/MyItemCreateView.vue` · `pages/MyItemEditView.vue` · `composables/useCatalogSuggestion.ts` · `composables/__tests__/useCatalogSuggestion.spec.ts`

- [ ] 거절하면 요청하지 않고 원문으로 저장한다 — `expect(catalogRequests).toHaveLength(0)` 이름 변경 후 이전 응답을 돌려줘도 expect(currentName).toBe(editedName).
- [ ] `pnpm test useCatalogSuggestion.spec.ts`로 첫 결과를 기록한다.
- [ ] #369의 연결과 #379의 OFF 유지를 검증한다. 미일치 후 명시 요청만 허용하고 선택과 표준명 교체를 분리한다. 수치·세부값 보존, 변경 후 재검사, 늦은 응답 폐기, 수정 중 본인 수량 차감을 검증한다.
- [ ] 같은 검사 통과와 위 인수 조건을 확인하고 결과를 이슈 초안에 붙인다.
- [ ] 변경 파일만 검토·커밋한다. `git commit -m "feat: 품목 후보 선택과 취소"`

### N2 · 후보 품질과 중단 확인

선행·관련 T3 · #264 PR #324 · #328 #329 · A 0.5 / B 1인일

파일 `recommendation/application/CatalogSuggestions.java` · `recommendation/CatalogSuggestionApiTest.java` · `docs/plan/ai-catalog-eval.md`

- [ ] assertThat(response.status()).isEqualTo(CatalogSuggestionStatus.OFF) — `assertThat(response.status()).isEqualTo("OFF")`
- [ ] `./gradlew test --tests '*CatalogSuggestionApiTest'`로 첫 결과를 기록한다.
- [ ] #324 병합분을 재사용하고 N04에서 20건을 독립 실행한다. 이름마다 10번 불러 [채점 기준](ai-catalog-eval.md#채점)을 넘는다. 실패 응답을 정답으로 치지 않는다. 원문 없는 지연·비용 기록과 독립 중단을 확인한다.
- [ ] 같은 검사 통과와 위 인수 조건을 확인하고 결과를 이슈 초안에 붙인다.
- [ ] 변경 파일만 검토·커밋한다. `git commit -m "feat: 후보 품질과 중단 확인"`

### N3 · 이름 매칭 최종 검수

선행·관련 N1 N2 · #263 · A 0.5 / B 0.5인일

파일 `pages/MyItemEditView.vue` · `pages/__tests__/MyItemEditView.spec.ts`

- [ ] 후보 실패에도 원문 저장과 확정이 가능하다 — `expect(savedName).toBe(originalName)`
- [ ] `pnpm test MyItemEditView.spec.ts`로 첫 결과를 기록한다.
- [ ] N06 두 계정으로 거절·OFF·시간 초과에서 확인 필요 유지, 후보 없음과 직접 추가·저장·확정, 다른 멤버 비공개를 확인한다.
- [ ] 같은 검사 통과와 위 인수 조건을 확인하고 결과를 이슈 초안에 붙인다.
- [ ] 변경 파일만 검토·커밋한다. `git commit -m "feat: 이름 매칭 최종 검수"`

### R1 · 반입 상태와 규칙 계약

선행·관련 N3 · #266 #267 · A 0.5 / B 2인일

파일 `backend/openapi.yaml` · `db/+V15__carriage_review.sql` · `carriage/api/CarriageByLocation.java` · `carriage/CarriagePreviewApiTest.java`

- [ ] assertThat(automaticCandidates).isEmpty() — `assertThat(result).isEqualTo("UNMATCHED")`
- [ ] `./gradlew test --tests '*CarriagePreviewApiTest'`로 첫 결과를 기록한다.
- [ ] R01·03. 검토 상태·범위를 결정 대기에서 합의하고 기존 CarriageResult.NEEDS_REVIEW와 매핑한다. 미검토를 통과 처리하지 않는다. 별칭은 기존 대조표를 재사용해 잘못된 동의어만 새 마이그레이션으로 고친다. 추천 숨김 API는 제외한다.
- [ ] 같은 검사 통과와 위 인수 조건을 확인하고 결과를 이슈 초안에 붙인다.
- [ ] 변경 파일만 검토·커밋한다. `git commit -m "feat: 반입 상태와 규칙 계약"`

### R2 · 합산 판정과 반입 화면

선행·관련 R1 · #267 #268 · A 2 / B 2.5인일

파일 `carriage/application/CarriageCheck.java` · `carriage/application/CarriageRules.java` · `carriage/ConfirmationApiTest.java` · `pages/MyItemsView.vue` · `pages/__tests__/MyItemsView.spec.ts`

- [ ] 기존_비공개_짐까지_합산하면_추가_배정이_막힌다 — `assertThat(allowedLocations).isEmpty()` 수량 1개→2개로 수정하면 합산 증가량은 1이다.
- [ ] `./gradlew test --tests '*ConfirmationApiTest'`로 첫 결과를 기록한다.
- [ ] R04~07. 출처 대조표의 미확인 항목을 재검토한다. 위치 금지·누적 제한을 한 판정으로 묶고 편집 대상은 기존 수량을 뺀다. 근거 부족·기한 초과는 확인 필요, 상세는 본인에게만 표시한다.
- [ ] 같은 검사 통과와 위 인수 조건을 확인하고 결과를 이슈 초안에 붙인다.
- [ ] 변경 파일만 검토·커밋한다. `git commit -m "feat: 합산 판정과 반입 화면"`

### R3 · 반입 통합 회귀

선행·관련 R2 · #266 · A 0.5 / B 0.5인일

파일 `carriage/CarriagePreviewSnapshotTest.java` · `docs/plan/ai-carriage-sources.md`

- [ ] 단건과_확정의_경고가_같다 — `assertThat(confirmWarnings).containsExactlyInAnyOrderElementsOf(previewWarnings)`
- [ ] `./gradlew test --tests '*CarriagePreviewSnapshotTest'`로 첫 결과를 기록한다.
- [ ] R08 합성 목록에서 항공편 없음·한도 미입력·위탁 0·노선 변경을 대조한다. 기존 경고 누락과 잘못된 허용 0건이 통과 조건이다.
- [ ] 같은 검사 통과와 위 인수 조건을 확인하고 결과를 이슈 초안에 붙인다.
- [ ] 변경 파일만 검토·커밋한다. `git commit -m "feat: 반입 통합 회귀"`

### W2 · 방 단위 모의 구분

선행·관련 #337 · W1 C1 · A 0.5 / B 1인일

파일 `backend/openapi.yaml` · `onboarding/application/TripCreation.java` · `+onboarding/BetaCohortApiTest.java` · `router/index.ts` · `pages/TripCreateView.vue`

- [ ] 같은_사람의_실제방과_모의방이_섞이지_않는다 — `assertThat(joinedCohort).isEqualTo("DEMO")`
- [ ] `./gradlew test --tests '*BetaCohortApiTest'`로 첫 결과를 기록한다.
- [ ] createTrip에 선택 betaCohort REAL 또는 DEMO 제안. /beta/demo에서 시작한 생성만 DEMO, 로그인 왕복 유지 후 성공·취소 시 초기화. 기존 방은 미분류로 베타 집계 제외. 내부는 별도 환경. 초대받은 사람은 서버의 방 분류를 상속한다.
- [ ] 같은 검사 통과와 위 인수 조건을 확인하고 결과를 이슈 초안에 붙인다.
- [ ] 변경 파일만 검토·커밋한다. `git commit -m "feat: 방 단위 모의 구분"`

### D1 · 분배 계약과 계산 엔진 검증

선행·관련 R3 · #269 #270 · PR #327 · A 0.5 / B 2.5인일

파일 `backend/openapi.yaml` · `+distribution/application/DistributionSolver.java` · `+distribution/DistributionBenchmarkTest.java` · `mocks/handlers.ts`

- [ ] arm64에서_6명_20개를_반복_계산한다 — `assertThat(elapsedMillis).isLessThanOrEqualTo(3000L)`
- [ ] `./gradlew test --tests '*DistributionBenchmarkTest'`로 첫 결과를 기록한다.
- [ ] D01~03. previewDistribution과 applyDistribution 계약·만료·멱등성·공개 범위를 합의한다. D02 10건을 D01의 MSW 응답과 D09의 기준 사례로 변환한다. Java 21 arm64에서 기동·메모리·동시성 비교 후 엔진을 ADR로 확정한다.
- [ ] 같은 검사 통과와 위 인수 조건을 확인하고 결과를 이슈 초안에 붙인다.
- [ ] 변경 파일만 검토·커밋한다. `git commit -m "feat: 분배 계약과 계산 엔진 검증"`

### D2 · 후보와 최적 배정

선행·관련 D1 · #270 · A 0 / B 4.5인일

파일 `+distribution/application/DistributionInput.java` · `distribution/application/DistributionSolver.java` · `+distribution/DistributionSolverTest.java`

- [ ] 세_명_여덟_개_이하는_독립_전수_최솟값과_같다 — `assertThat(actualExcessG).isEqualTo(exhaustiveMinimumG)`
- [ ] `./gradlew test --tests '*DistributionSolverTest'`로 첫 결과를 기록한다.
- [ ] D05·07·09. Solution solve(DistributionInput input)와 같은 패키지의 Solution 레코드. 인당 기존 짐과 가방을 한 번만 합산하고 미정 한 줄 전체를 한 위치에 둔다. 초과 최소→최소 여유 최대→고정 ID 순. 전원 항공편 없으면 무게 격차 최소. 전수 불일치 0건과 동일 결과·3초를 재검사한다.
- [ ] 같은 검사 통과와 위 인수 조건을 확인하고 결과를 이슈 초안에 붙인다.
- [ ] 변경 파일만 검토·커밋한다. `git commit -m "feat: 후보와 최적 배정"`

### D4 · 분배 진입과 충돌 복구

선행·관련 D1 · #271 · A 5 / B 0인일

파일 `pages/TripHomeView.vue` · `+composables/useDistribution.ts` · `+pages/__tests__/DistributionFlow.spec.ts`

- [ ] 409 뒤 이전 결과를 재적용하지 않는다 — `expect(applyRequests).toHaveLength(1)`
- [ ] `pnpm test DistributionFlow.spec.ts`로 첫 결과를 기록한다.
- [ ] D04·06·08·11. useDistribution()에서 preview(): Promise<void>, apply(): Promise<void> 제공. 미확정·무게 누락·미정 없음 안내, 전후 무게와 담당·위치, 취소·초과·시간 초과 표시. 5초 갱신은 계산을 호출하지 않는다. 같은 요청 재시도만 키 재사용, 410은 새 계산.
- [ ] 같은 검사 통과와 위 인수 조건을 확인하고 결과를 이슈 초안에 붙인다.
- [ ] 변경 파일만 검토·커밋한다. `git commit -m "feat: 분배 진입과 충돌 복구"`

### D3 · 미리보기와 일괄 적용

선행·관련 D2 · #270 · A 0 / B 4.5인일

파일 `+distribution/api/DistributionController.java` · `+distribution/application/DistributionService.java` · `+distribution/DistributionApplyApiTest.java` · `+distribution/DistributionConcurrencyTest.java`

- [ ] 미리보기_뒤_담당이_바뀌면_하나도_적용하지_않는다 — `assertThat(after).isEqualTo(beforeApply)` 확정 후 동료 체크와 겹쳐도 반영된 신규 행은 0개다.
- [ ] `./gradlew test --tests '*DistributionConcurrencyTest'`로 첫 결과를 기록한다.
- [ ] D10·12·13. preview(long tripId, long userId)와 apply(long tripId, long userId, String previewId, String key)는 D1 응답 DTO를 돌려준다. 적용 시 재검증·한 트랜잭션·충돌 409·만료 410. 키 재전송, 동시 체크·퇴장·규칙 변경, 타인 상세 미노출과 롤백을 검사한다.
- [ ] 같은 검사 통과와 위 인수 조건을 확인하고 결과를 이슈 초안에 붙인다.
- [ ] 변경 파일만 검토·커밋한다. `git commit -m "feat: 미리보기와 일괄 적용"`

### W4 · 의견 저장과 재시도

선행·관련 #340 · W1 · A 1.5 / B 1.5인일

파일 `backend/openapi.yaml` · `+feedback/api/FeedbackController.java` · `+feedback/FeedbackApiTest.java` · `+pages/FeedbackView.vue` · `+pages/__tests__/FeedbackView.spec.ts`

- [ ] 같은_키로_재시도하면_한_건만_저장한다 — `assertThat(repository.count()).isEqualTo(1L)`
- [ ] `./gradlew test --tests '*FeedbackApiTest'`로 첫 결과를 기록한다.
- [ ] 계약 초안 POST /feedback에 Idempotency-Key와 {category, text, screen, version}을 받아 201 {id} 반환. 로그인 사용자별 중복 방지·길이·횟수 제한과 별도 저장 테이블 적용. 메뉴와 오류 화면에서 진입, 실패해도 초안 유지. 로그인 전에는 문의 연락처 제공.
- [ ] 같은 검사 통과와 위 인수 조건을 확인하고 결과를 이슈 초안에 붙인다.
- [ ] 변경 파일만 검토·커밋한다. `git commit -m "feat: 의견 저장과 재시도"`

### D5 · 실기기 자동 분배 통합

선행·관련 D3 D4 · #269 #271 · A 2 / B 1인일

파일 `pages/__tests__/DistributionFlow.spec.ts` · `distribution/DistributionApplyApiTest.java`

- [ ] 적용 후 다시 연 방에서 담당과 위치가 일치한다 — `expect(reloadedAssignments).toEqual(previewAssignments)`
- [ ] `pnpm test DistributionFlow.spec.ts`로 첫 결과를 기록한다.
- [ ] D14·15. 두 계정 적용 전후와 세 번째 멤버의 수동 변경을 확인한다. 기존 담당·체크 유지, 새 차단이면 확정 해제·새 경고면 재확인·영향이 없으면 확정 유지, 비공개 미노출, 장애 시 수동 전환. 단순히 버튼이 보이는 상태는 통과가 아니다.
- [ ] 같은 검사 통과와 위 인수 조건을 확인하고 결과를 이슈 초안에 붙인다.
- [ ] 변경 파일만 검토·커밋한다. `git commit -m "feat: 실기기 자동 분배 통합"`

### W3 · 행동 분석과 오류 정보 제한

선행·관련 #343 · W2 N3 D4 · A 2 / B 1.5인일

파일 `main.ts` · `+utils/betaEvents.ts` · `+__tests__/betaEvents.spec.ts` · `expense/application/Settlement.java`

- [ ] 거부 또는 철회 후 초대 URL과 입력값이 전송되지 않는다 — `expect(transport).not.toHaveBeenCalled()` 초대 토큰이 든 URL에서 철회 후 호출 증가량 0을 확인한다.
- [ ] `pnpm test betaEvents.spec.ts`로 첫 결과를 기록한다.
- [ ] trackBeta(event: BetaEvent): void 허용 목록과 동의 철회를 먼저 구현한다. PostHog 자동 수집을 차단하고 이벤트 표에 맞춰 연결한다. 원본 오류·스택의 경로·금액·멤버 ID를 버린다. 분석 동의 전 분석 서비스 전송 0건과 동의 후 중복 0건을 네트워크에서 확인한다.
- [ ] 같은 검사 통과와 위 인수 조건을 확인하고 결과를 이슈 초안에 붙인다.
- [ ] 변경 파일만 검토·커밋한다. `git commit -m "feat: 행동 분석과 오류 정보 제한"`

### I2 · 장애·백업·복구 훈련

선행·관련 #352 · I1 · #67 #204 #205 #206 · A 0.5 / B 2인일

파일 `infra/deploy/release.sh` · `infra/tests/test-deploy.sh` · `infra/tests/test-backup.sh` · `.github/workflows/production-monitor.yml`

- [ ] test_rollback_preserves_schema — `test "$active_image" = "$last_healthy_image"`
- [ ] `bash infra/tests/test-deploy.sh`로 첫 결과를 기록한다.
- [ ] 기존 모니터·배포를 재사용한다. #204는 수동 실행과 구분해 예약 실행 이력과 Discord 테스트 수신을 모두 확인한다. 검증 DB에 익명 합성 덤프 복원, 실패 알림·로그 한도 확인. 새 스키마에서 직전 앱이 읽고 쓰는지 검사하고 불가하면 배포 중단 및 복구 훈련. backend와 frontend가 같은 계약 버전이어야 한다.
- [ ] 같은 검사 통과와 위 인수 조건을 확인하고 결과를 이슈 초안에 붙인다.
- [ ] 변경 파일만 검토·커밋한다. `git commit -m "feat: 장애·백업·복구 훈련"`

### Q1 · 첫 외부 공개 판정

선행·관련 #353 · D5 W3 W4 I2 · #14 #67 · A 2 / B 1.5인일

파일 `infra/tests/test-backup.sh` · `docs/product/test-scenarios.md` · `docs/product/beta-scenarios.md`

- [ ] test_backup_failure — `test "$notification_count" -eq 1`
- [ ] `bash infra/tests/test-backup.sh`로 첫 결과를 기록한다.
- [ ] Alpha에서 복구·AI 비용 중단·세 계정 NT52·NT53·NT18·NT33·NT46과 iOS/Android 카카오톡을 검증한다. 후보 SHA와 실제 결과를 남긴 뒤 공개표 전부 충족 시에만 0.1 모의팀 1~2개에 전달한다.
- [ ] 같은 검사 통과와 위 인수 조건을 확인하고 결과를 이슈 초안에 붙인다.
- [ ] 변경 파일만 검토·커밋한다. `git commit -m "test: 첫 외부 공개 판정"`

### W5 · 주소와 PWA 재진입

선행·관련 #346 · I1 W1 · #2 #6 · A 1.5 / B 1인일

파일 `frontend/public/manifest.webmanifest` · `+composables/useInstallGuide.ts` · `+pages/__tests__/InstallGuide.spec.ts` · `infra/README.md`

- [ ] 카카오톡에서 설치를 닫아도 같은 방으로 복귀한다 — `expect(guideShownAgain).toBe(false)`
- [ ] `pnpm test InstallGuide.spec.ts`로 첫 결과를 기록한다.
- [ ] 도메인 구매 승인 후 DNS·TLS·PUBLIC_ORIGIN·카카오 콜백을 함께 전환한다. 기존 초대 경로를 유지하고 세션이 없으면 재인증 후 같은 방을 연다. standalone, 설치 후 재안내 없음, 메뉴 재진입, 연결 끊김 재시도와 360px 확인. 개인 API 응답 캐시 금지.
- [ ] 같은 검사 통과와 위 인수 조건을 확인하고 결과를 이슈 초안에 붙인다.
- [ ] 변경 파일만 검토·커밋한다. `git commit -m "feat: 주소와 PWA 재진입"`

### W6 · Sheets 동기화·운영 요약

선행·관련 #349 · W4 W3 · A 1 / B 2인일

파일 `+feedback/application/SheetExport.java` · `+feedback/SheetExportTest.java` · `+feedback/application/DailySummary.java`

- [ ] 전송_직후_중단돼도_재처리하면_한_행이다 — `assertThat(rowsForFeedback).hasSize(1)`
- [ ] `./gradlew test --tests '*SheetExportTest'`로 첫 결과를 기록한다.
- [ ] exportApproved(): int는 운영자가 검토한 요약만 불변 ID로 대조해 단일 작업자가 재시도한다. 수식 실행 차단, 원문·토큰 제외. Forms 두 개를 분리하고 합성 응답으로 시트와 Discord 일일 건수 일치 확인. 실패해도 DB 저장은 성공한다.
- [ ] 같은 검사 통과와 위 인수 조건을 확인하고 결과를 이슈 초안에 붙인다.
- [ ] 변경 파일만 검토·커밋한다. `git commit -m "feat: Sheets 동기화·운영 요약"`

### Q2 · 전체 베타 전 운영 리허설

선행·관련 #355 · Q1 W5 W6 · A 1.5 / B 1인일

파일 `pages/__tests__/InstallGuide.spec.ts` · `docs/product/beta-survey.md` · `docs/plan/beta-roadmap.md`

- [ ] 독립 실행 시 여행방을 잃지 않는다 — `expect(reopenedTripId).toBe(invitedTripId)`
- [ ] `pnpm test InstallGuide.spec.ts`로 첫 결과를 기록한다.
- [ ] 0.1 관찰 후 차단 결함 재검증. 실제 기기로 홈 재실행, 기존 초대 주소 호환, 합성 의견·일일 보고·전송 철회 확인 후 0.2를 연다. 신규 개발 기간과 모집 대기는 별도다.
- [ ] 같은 검사 통과와 위 인수 조건을 확인하고 결과를 이슈 초안에 붙인다.
- [ ] 변경 파일만 검토·커밋한다. `git commit -m "test: 전체 베타 전 운영 리허설"`

### X1 · 토스 기술 실험

선행·관련 #358 · I1 · 별도 경로 · A 1 / B 2인일

파일 `docs/plan/apps-in-toss.md` · `router/goToLogin.ts` · `api/client.ts`

- [ ] 웹 세션 없이 초대 방으로 돌아온다 — `expect(actualTripId).toBe(invitedTripId)`
- [ ] `pnpm build`로 첫 결과를 기록한다(빌드 후 토스 기기 검증 별도).
- [ ] 격리 브랜치에서만 실행한다. 스파이크 결과를 기록한 뒤 운영 번들에 SDK·실험 키가 없는지 확인한다. 베타 필수 경로를 지연시키지 않는다.
- [ ] 같은 검사 통과와 위 인수 조건을 확인하고 결과를 이슈 초안에 붙인다.
- [ ] 변경 파일만 검토·커밋한다. `git commit -m "test: 토스 기술 실험"`

## 산출물별 검토 순서

한 묶음이 여러 PR이면 [원 작업표](ai-packing-wbs.md)의 아래 각 ID에 앞의 5단계를 각각 적용한다. 완료된 산출물은 증거만 대조한다. 공수를 다시 합산하지 않는다.

| 묶음 | 독립 검토 순서와 인수인계 |
|---|---|
| T1~T3 | #311 시드 확인 → #318 지시문 회귀 → T14 두 계정 → T15 검증 환경에서 #329 첫 호출 확인. T1·T2가 같은 캐시를 다루므로 마이그레이션 전후를 대조한다 |
| N1~N3 | N03 목 응답 → N05 기존 연결 검증, N04 평가 → N06 두 계정. 새 요청 전에 [외부 처리](beta-infrastructure.md) 조건을 확인한다 |
| R1~R3 | R01 계약 → R03 새 테이블 → R05 합산 → R07 검토 데이터. R06 화면은 R01 이후 목으로 시작하고 R08에서 실제 계약을 대조한다 |
| D1~D5 | D01 계약 → D02 기존 사례 연결·D03 엔진 선정 → D05 입력 → D07 계산 → D09 전수 검증 → D10 미리보기 → D12 일괄 적용 → D13 잠금 회귀. 화면은 D04 → D06 → D08 → D11을 병행하고 D14 → D15에서 합친다 |
| W1~W6 | [승인할 화면 흐름](../design/beta-flows.md), [분석 계약과 시트](beta-analytics.md)를 기준으로 API·화면·전송기를 따로 검토한다. W2에는 trip의 nullable 분류, W4에는 feedback과 전송 대기 상태를 새 Flyway 파일로 추가한다. 스키마 변경마다 기존 방과 권한 테스트를 먼저 실행한다 |
| I1·I2·Q1·Q2 | [복구 절차](beta-infrastructure.md) → [현장 진행표](../product/beta-scenarios.md) → [설문](../product/beta-survey.md). [운영 스킬 3개](beta-roadmap.md)는 해당 묶음에서 따로 검토한다 |

## 통합 검증

- [ ] backend에서 `./gradlew check` 성공, OpenAPI 계약·권한·동시성 회귀 0건. API 작업은 명세 합의 → 실패 테스트 → 구현 → 기존 BE 하네스 순서를 지킨다.
- [ ] frontend에서 `pnpm api:generate && pnpm check && pnpm build && pnpm build-storybook` 성공. 생성 타입은 커밋하지 않는다. FE 하네스의 오류·권한·MSW 검토와 화면 캡처를 남긴다.
- [ ] 루트에서 `bash infra/tests/test-host.sh && bash infra/tests/test-deploy.sh && bash infra/tests/test-backup.sh` 모두 종료 코드 0. 실제 릴리스는 [공개표](beta-roadmap.md)를 별도로 통과해야 한다.
- [ ] 모든 PR은 사람이 확인한 뒤 올린다. 사용자 기록·비밀 키·초대 주소가 담긴 원본 증거를 첨부하지 않는다.

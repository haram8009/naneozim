# 분담판 자동 분배 시나리오와 기준 답안 (D02)

AI·D 작업표 [D02](ai-packing-wbs.md) 산출물 · 계산 규칙: [분배 설계 검토](ai-integrated-wbs.md) 2장 · 예시: [분배 제안](../product/ai-distribution-proposal.md) · 데이터: [distribution.ts](../../frontend/src/mocks/distribution.ts) · 검사: [distribution.spec.ts](../../frontend/src/mocks/__tests__/distribution.spec.ts)

자동 분배의 입력과 기대 결과 10건이다. [분배 API 계약(D01)](ai-integrated-wbs.md#d01-버튼-자동-분배-계약)과 백엔드 정답 비교(D09)에 쓴다.

기준 답안은 손으로 계산해 적었고, 테스트가 같은 규칙으로 모든 배정을 따져 본 결과와 대조한다. 규칙을 바꾸면 테스트의 계산과 답을 함께 고친다.

## 시나리오

멤버는 시온(1)·하람(2), 기내 한도 7kg·위탁 한도 15kg이다(C06의 지금 무게, C10의 항공편 없음은 따로 적는다).

| ID | 상황 | 기준 답안 |
|---|---|---|
| C01 | 분배 제안 1장. 시온 위탁 13.2kg·하람 14kg, 미정 삼각대 1.5kg·수건 0.8kg(위탁만) | 삼각대 → 시온, 수건 → 하람. 초과 0. 네 조합의 초과가 0·0.5·0.5·1.3kg인 것도 확인한다 |
| C02 | 삼각대는 이미 하람 담당(고정)이라 하람 15.5kg | 수건 → 시온. 기존 초과 0.5kg는 그대로이고 새 초과는 없다 |
| C03 | 하람이 짐 목록을 확정하지 않음 | 계산하지 않는다: `NOT_ALL_CONFIRMED`(하람) |
| C04 | 수건 무게가 비어 있음 | 계산하지 않는다: `WEIGHT_MISSING`(수건) |
| C05 | 미정 공용 짐이 없음 | 계산하지 않는다: `NOTHING_TO_ASSIGN` |
| C06 | 남은 자리 시온 기내 1kg·위탁 0.5kg, 하람 기내 0.2kg·위탁 1.5kg. 보드게임 0.9kg·돗자리 1.2kg | 돗자리 → 하람 위탁, 보드게임 → 시온 기내. 초과 0 |
| C07 | 손소독제는 반입 규칙 미확인([R04](ai-carriage-sources.md)) | 손소독제는 자동 적용에서 뺀다(`RULE_UNCONFIRMED`). 수건 → 시온 |
| C08 | 공용 보조배터리(기내만, 1인 2개). 시온은 개인 보조배터리 2개를 이미 가짐 | 보조배터리 → 하람 기내. 한도가 없었다면 시온에게 갔다 |
| C09 | C08에서 하람도 2개를 가짐 | 맡을 사람이 없어(`NO_CANDIDATE`) 일괄 적용을 보류한다 |
| C10 | 둘 다 항공편 없음. 전체 무게 시온 8kg·하람 9kg | 삼각대 → 시온, 수건 → 하람. 차이 0.3kg가 가장 작다. 미리보기 위치는 `null` |

## D09 정답 비교와 성능 검사

2026-12-23에 D07 계산기 `2f27ce53`을 검증했다. [전수 계산](../../backend/src/test/java/com/naneozim/carriage/application/DistributionOracle.java)은 D05 형식의 입력만 공유한다. 가능한 배정을 모두 열거한 뒤 수량·용량과 위치별 무게를 다시 합산한다. 같은 점수에서는 짐 ID, 멤버 ID, 기내·위탁 순으로 먼저 나온 답을 쓴다.

- [무작위 입력](../../backend/src/test/java/com/naneozim/carriage/application/DistributionSamples.java) 300건은 Java Random 시드 270000~270299, 1~3명, 1~8행이다. 최적 배정 224건은 담당과 위치까지 일치했다. 후보가 없는 39건과 개별 후보는 있지만 합산 한도를 넘는 37건은 모두 INFEASIBLE이었다.
- 3명·8행에서 각 행의 기내·위탁 후보를 모두 열면 6⁸ = 1,679,616가지다. 이 경우에도 전수 계산과 일치했다.
- 6명·20행은 각자 기내 1kg와 위탁 2kg가 남고 미정 짐은 총 18kg이다. 20행을 빠짐없이 한 번씩 배정하고 여섯 명 모두 두 칸을 정확히 채웠다. 초과 합 0g, 최소 여유 0g이므로 두 목표 모두 최적이다.

| Java 21 실행 환경 | 첫 계산(ms) | 이어서 4회(ms) | 상태와 배정 |
|---|---:|---|---|
| Windows amd64 | 37.617 | 12.866, 7.683, 5.963, 6.258 | 5회 모두 OPTIMAL, 동일 |
| Docker linux/arm64 에뮬레이션 | 1117.093 | 124.111, 68.465, 50.087, 47.317 | 5회 모두 OPTIMAL, 동일 |

입력 생성과 JVM 시작을 제외하고 `solve` 호출만 쟀다. 환경 간에도 20행의 배정이 같았다. 이 결과는 대표 입력 한 건의 반복 측정이다. 실제 ARM 서버와 다양한 입력의 3초 충족 여부는 별도로 확인해야 한다.

[Distribution ARM64](../../.github/workflows/distribution-arm.yml)는 분배 계산 코드나 테스트가 바뀐 PR에서 네이티브 ARM 러너로 같은 사례를 5회 실행한다. 실행 요약에 각 회차 시간과 최종 배정을 남긴다. 운영 서버 부하 측정은 포함하지 않는다.

저장소 루트에서 다음 명령으로 [검증 테스트](../../backend/src/test/java/com/naneozim/carriage/application/DistributionVerificationTest.java)와 반복 측정을 실행한다. 마지막 출력의 배정 목록을 두 환경에서 대조한다. Windows에서는 로컬 Java 클래스 경로 구분자로 세미콜론을 쓴다.

```sh
cd backend
./gradlew test --tests '*DistributionVerificationTest'
main=com.naneozim.carriage.application.DistributionSamples
java -cp 'build/classes/java/test:build/classes/java/main' "$main"
docker run --rm --network none --platform linux/arm64 --memory 1g --cpus 2 --user 1000:1000 \
  -v "$PWD/build/classes/java:/app:ro" eclipse-temurin:21-jre-noble \
  java -XX:MaxRAMPercentage=75 -cp '/app/test:/app/main' "$main"
```

## 계산에서 정한 것

문서의 규칙을 계산으로 옮기며 아래처럼 읽었다. D01·D07에서 다르게 정하면 데이터와 테스트를 고친다.

- **진입 조건**: 미확정, 미정 0개, 무게 누락을 한 번에 모두 알린다. 하나라도 있으면 계산하지 않는다.
- **순서**: 초과 합 최소 → 멤버별 남은 자리(기내 + 위탁) 합의 최솟값 최대 → 짐 번호 순으로 멤버 순서·위치 순서(기내 먼저)가 앞선 안. 선호 조건은 이번 범위(버튼 자동 분배)에 없어 뺐다.
- **위탁 한도 0**인 멤버에게는 위탁을 후보로 두지 않는다.
- **반입 규칙 미확인** 짐은 빼고 나머지만 나눈다. **맡을 사람이 아무도 없는** 짐이 있으면 전체를 보류한다(분배 제안 3장 2).
- **항공편 없음**은 모두 항공편이 없을 때만 전체 무게 차이로 나눈다. 일부만 없는 팀(집중 배정 표시, 설계 검토 P1)은 이 10건에 넣지 않았다.

## D03 기준 답안 실행

Java 21에서 [계산 입력과 전수 계산](../../backend/spikes/distribution-engine/src)을 확인한다. C03~C05는 계산 전 차단 사례라 제외한다. C07은 미확인 짐을 뺀 뒤의 입력이다. C01과 C02는 기내에 각자 5kg을 이미 실었다고 본다.

```sh
cd backend/spikes/distribution-engine
javac -encoding UTF-8 -d build/reference src/Engine.java src/Problem.java src/Exhaustive.java src/Cases.java src/ReferenceCheck.java
java -cp build/reference ReferenceCheck
```

전수 계산은 최대 3명·8행까지만 한다. 같은 품목의 행은 각각 배정하고 멤버별 수량만 더한다. 항공편이 없는 멤버의 짝수 자리 번호는 계산용이며 API 위치는 `null`이다.

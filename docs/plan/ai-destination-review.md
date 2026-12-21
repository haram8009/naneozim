# 미리 만든 여행지 태그 검토 규칙 (T08)

AI·T 작업표 [T08](ai-packing-wbs.md) 산출물 · 태그 기준: [설계 7장](ai-packing.md#7-여행지-맞춤-초기-짐-추천) · 고친 결과: [destination-tags.json](../../backend/seed/destination-tags.json) · 검토일: [destination-reviews.json](../../backend/seed/destination-reviews.json) · 결정: [결정 기록](../decisions/log.md) 12/21

T07이 AI로 만든 30곳 × 12개월(360칸)을 설계 7장 기준으로 점검했다. 360칸 중 354칸을 아래 규칙으로 고쳤다.

## AI 결과에서 본 문제

- 여행지로 정해지는 태그가 달마다 들쭉날쭉했다. TAP_WATER는 동남아·중국에서 붙어야 할 칸 대부분에 없었다(18칸 → 고친 뒤 168칸). LONG_FLIGHT는 7시간 안 되는 곳 6칸에 붙었고, THEME_PARK는 도쿄·오사카·홍콩에 없었다.
- 날씨가 기준과 달랐다. 푸껫 12월 COLD, 삿포로 2월 WATER, 제주 10월 HOT(최고 28℃ 미만), 발리 건기의 RAINY처럼 우기·장마가 아닌 달의 RAINY가 90칸이었다.

## 규칙

- **늘 붙는 태그**: TAP_WATER, LONG_FLIGHT, DRESS_CODE, WALKING, SHOPPING, THEME_PARK, DRIVE, HIKING, CAMPING은 여행지에 따라 정해지므로 12개월 모두 붙이거나 모두 뺀다. LONG_FLIGHT는 인천 출발 직항의 예정 소요 시간이 7시간 이상인 발리에 붙였다.
- **달마다 붙는 태그**: 날씨(HOT, COLD, RAINY, TEMP_GAP, STRONG_SUN, DRY)는 평년 기후로, MOSQUITO·DUST·WATER·SNOW_SPORT는 그 계절에 흔한지로 정했다. 온대 여행지의 STRONG_SUN은 5~8월, 해변 여행지는 물놀이 철과 같게 두었다.
- 기후 값은 평년값 기준이라 경계에 걸린 달(도쿄 9월 HOT, 칭다오 7월 HOT, 국내 DUST 3~4월)은 실서버 결과와 대조할 때(T15) 다시 본다.

## 여행지별

| 여행지 | 늘 | 달마다 | 근거 |
|---|---|---|---|
| 제주 | WALKING, DRIVE | HOT 7~8 · COLD 12~2 · RAINY 6~8 · MOSQUITO 6~9 · DUST 3~4 · WATER 7~8 · STRONG_SUN 5~8 | 해안이라 일교차 10℃ 미만. 렌터카 여행이 대표 |
| 부산 | WALKING | HOT 7~8 · COLD 12~2 · RAINY 6~8 · DRY 12~2 · MOSQUITO 6~9 · DUST 3~4 · WATER 7~8 · STRONG_SUN 5~8 | 겨울이 맑고 건조하다 |
| 강릉 | WALKING, DRIVE | HOT 7~8 · COLD 12~3 · RAINY 6~8 · DRY 12~2 · MOSQUITO 6~9 · DUST 3~4 · WATER 7~8 · STRONG_SUN 5~8 | 영동 겨울은 건조하다 |
| 경주 | WALKING | HOT 6~8 · COLD 11~3 · RAINY 6~8 · TEMP_GAP 3~5, 9~11 · DRY 12~2 · MOSQUITO 6~9 · DUST 3~4 · STRONG_SUN 5~8 | 내륙 분지라 봄·가을 일교차가 크다. 물놀이 여행지 아님 |
| 여수 | WALKING, DRIVE | HOT 7~8 · COLD 12~2 · RAINY 6~8 · MOSQUITO 6~9 · DUST 3~4 · WATER 7~8 · STRONG_SUN 5~8 |  |
| 도쿄 | WALKING, SHOPPING, THEME_PARK | HOT 7~8 · COLD 12~2 · RAINY 6~7 · DRY 12~2 · MOSQUITO 6~9 · STRONG_SUN 5~8 | 디즈니가 대표. 겨울이 맑고 매우 건조하다. 수돗물은 마셔도 된다 |
| 오사카 | WALKING, SHOPPING, THEME_PARK | HOT 7~9 · COLD 12~2 · RAINY 6~7 · MOSQUITO 6~9 · STRONG_SUN 5~8 | USJ가 대표 |
| 교토 | WALKING | HOT 6~9 · COLD 12~3 · RAINY 6~7 · TEMP_GAP 3~5, 10~11 · MOSQUITO 6~9 · STRONG_SUN 5~8 | 분지라 여름이 덥고 겨울이 춥다. 일교차가 크다 |
| 후쿠오카 | WALKING, SHOPPING | HOT 7~8 · COLD 1~2 · RAINY 6~7 · MOSQUITO 6~9 · STRONG_SUN 5~8 | 12월 최저는 5℃를 조금 넘는다 |
| 삿포로 | WALKING, DRIVE | COLD 11~4 · TEMP_GAP 4~5, 10 · SNOW_SPORT 12~3 · STRONG_SUN 6~8 | 장마가 없다. 8월 최고 26℃라 HOT 아님. 홋카이도 렌터카 여행이 흔하다 |
| 오키나와 | DRIVE | HOT 6~9 · RAINY 5~6 · MOSQUITO 4~10 · WATER 4~10 · STRONG_SUN 4~10 | 장마 5~6월. 렌터카 여행이 대표. 겨울 최저 14℃ |
| 나고야 | WALKING, SHOPPING | HOT 7~9 · COLD 12~3 · RAINY 6~7 · TEMP_GAP 3~5, 10~11 · DRY 12~2 · MOSQUITO 6~9 · STRONG_SUN 5~8 |  |
| 마쓰야마 | WALKING | HOT 7~9 · COLD 12~3 · RAINY 6~7 · MOSQUITO 6~9 · STRONG_SUN 5~8 |  |
| 다낭 | TAP_WATER | HOT 4~10 · RAINY 9~12 · MOSQUITO 1~12 · WATER 2~8 · STRONG_SUN 2~8 | 우기 9~12월, 바다는 2~8월이 잔잔하다 |
| 나트랑 | TAP_WATER | HOT 2~11 · RAINY 9~12 · MOSQUITO 1~12 · WATER 1~8 · STRONG_SUN 1~8 | 우기 9~12월 |
| 푸꾸옥 | TAP_WATER | HOT 1~12 · RAINY 5~10 · MOSQUITO 1~12 · WATER 1~12 · STRONG_SUN 1~12 | 우기 5~10월 |
| 하노이 | TAP_WATER, WALKING | HOT 4~10 · RAINY 5~9 · MOSQUITO 4~10 · DUST 11~3 · STRONG_SUN 5~9 | 겨울(11~3월) 미세먼지가 잦다. 1월 최저 14℃라 COLD 아님 |
| 방콕 | TAP_WATER, DRESS_CODE, WALKING, SHOPPING | HOT 1~12 · RAINY 5~10 · MOSQUITO 1~12 · DUST 1~3 · STRONG_SUN 1~12 | 왕궁·사원 복장 제한. 건기 1~3월 미세먼지. 물놀이 여행지 아님 |
| 푸껫 | TAP_WATER | HOT 1~12 · RAINY 5~10 · MOSQUITO 1~12 · WATER 1~12 · STRONG_SUN 1~12 | 우기 5~10월. 12월 COLD는 오류 |
| 세부 | TAP_WATER | HOT 1~12 · RAINY 6~12 · MOSQUITO 1~12 · WATER 1~12 · STRONG_SUN 1~12 | 우기 6~12월 |
| 보라카이 | TAP_WATER | HOT 1~12 · RAINY 6~11 · MOSQUITO 1~12 · WATER 1~12 · STRONG_SUN 1~12 | 우기 6~11월 |
| 발리 | TAP_WATER, LONG_FLIGHT, DRESS_CODE | HOT 1~12 · RAINY 11~3 · MOSQUITO 1~12 · WATER 1~12 · STRONG_SUN 1~12 | 우기 11~3월, 건기 4~10월. 사원 사롱 착용. [인천→발리 KE433](https://www.flight.info/KE433) 7시간 5분 |
| 코타키나발루 | TAP_WATER | HOT 1~12 · RAINY 5~12 · MOSQUITO 1~12 · WATER 1~12 · STRONG_SUN 1~12 | 건기 2~4월 |
| 싱가포르 | WALKING, SHOPPING | HOT 1~12 · RAINY 11~1 · MOSQUITO 1~12 · STRONG_SUN 1~12 | 북동 몬순 11~1월이 가장 비가 잦다. 수돗물은 마셔도 된다 |
| 타이베이 | TAP_WATER, WALKING, SHOPPING | HOT 5~9 · RAINY 5~6 · MOSQUITO 5~10 · STRONG_SUN 5~9 | 매우(梅雨) 5~6월. 수돗물은 끓여 마신다. 1월 최저 13℃라 COLD 아님 |
| 홍콩 | WALKING, SHOPPING, THEME_PARK | HOT 5~9 · RAINY 5~9 · MOSQUITO 4~10 · STRONG_SUN 5~9 | 디즈니가 대표. 겨울 최저 15℃라 COLD 아님 |
| 상하이 | TAP_WATER, WALKING, SHOPPING | HOT 6~9 · COLD 12~2 · RAINY 6~7 · MOSQUITO 6~9 · DUST 12~3 · STRONG_SUN 5~8 | 장마(메이위) 6~7월. 겨울 미세먼지 |
| 칭다오 | TAP_WATER, WALKING | HOT 7~8 · COLD 12~3 · RAINY 7~8 · DRY 12~2 · MOSQUITO 6~9 · DUST 12~4 · WATER 7~8 · STRONG_SUN 5~8 | 겨울·봄 미세먼지와 황사 |
| 괌 | SHOPPING, DRIVE | HOT 1~12 · RAINY 7~11 · MOSQUITO 1~12 · WATER 1~12 · STRONG_SUN 1~12 | 우기 7~11월. 쇼핑과 렌터카가 흔하다 |
| 사이판 | TAP_WATER | HOT 1~12 · RAINY 7~11 · MOSQUITO 1~12 · WATER 1~12 · STRONG_SUN 1~12 | 우기 7~11월. 수돗물이 짜서 마시지 않는다 |

## 지시문 평가 (BE #318)

위 규칙으로 고친 360칸을 정답으로, 지시문 결과의 칸 일치율을 쟀다. 모델 gpt-5.4-nano, 12/22, 실행마다 호출 360번·실패 0번. 결과와 만드는 법은 [backend/seed/eval](../../backend/seed/eval/agreement.md).

| 지시문 | 전체 일치 | 늘 붙는 태그 일치 | 달마다 태그 일치 | 늘 붙는 태그가 12개월 같은 여행지 |
|---|---:|---:|---:|---:|
| 버전 1 (고치기 전, #301) | 6 (1.7%) | 33 (9.2%) | 68 (18.9%) | 0 / 30 |
| 버전 2 첫 안 (나눠 묻기만) | 2 (0.6%) | 24 (6.7%) | 40 (11.1%) | 30 / 30 |
| 버전 2 (일반 기준 보강, 지금 코드) | 5 (1.4%) | 36 (10.0%) | 45 (12.5%) | 30 / 30 |

- 늘 붙는 태그는 12개월 같아졌다. 대신 첫 달에 고른 값이 틀리면 12개월이 같이 틀린다. 첫 안은 LONG_FLIGHT를 7시간 안 되는 11곳에 붙였고(132칸), '인천 출발 직항 7시간 이상'으로 기준을 적은 지금 코드에서는 사라졌다. WALKING·TAP_WATER·SHOPPING은 여전히 정답보다 많이 붙인다.
- 달마다 태그는 버전 1보다 낮다. 지금 코드는 MOSQUITO(121칸)·STRONG_SUN(116칸)을 정답보다 덜 붙인다. 같은 지시문도 실행마다 결과가 크게 달라 칸 일치율의 차이 몇 %p는 의미가 작다.
- 지역 예시(동남아는 COLD 아님 등)를 지시문에 넣는 안은 쓰지 않았다. 여행지마다 기후가 달라 끝없이 늘어나고, 예시가 이 30곳의 정답에서 나와 평가가 부풀기 때문이다.
- 칸 일치율은 한 칸의 태그가 모두 맞아야 해 낮게 보인다. 지금 코드의 달마다 태그를 태그별로 보면 정밀도 68%·재현율 54%다. HOT 83%·71%, MOSQUITO 93%·46%, STRONG_SUN 85%·45%, WATER 64%·74%이고, 약한 것은 RAINY 54%·51%, TEMP_GAP 19%·32%, DRY 8%·22%, DUST 0%·0%다. 추천 짐은 모두 미선택으로 시작하므로 날씨 태그도 기후 데이터 없이 모델에 맡긴다(#367 닫음). 약한 태그는 T15에서 실제 추천을 보고 정한다.
- 미리 만든 30곳은 #311 뒤로 검토한 SEEDED 행을 읽어 모델을 부르지 않는다. 이 일치율은 30곳 밖의 여행지를 실시간으로 만들 때의 품질이다.

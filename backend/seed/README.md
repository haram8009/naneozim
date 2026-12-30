# 미리 만든 여행지 태그

AI·T 작업표 [T07](../../docs/plan/ai-packing-wbs.md)의 산출물이다. [미리 만들 여행지 30곳](../../docs/plan/ai-destinations.md) × 12개월의 태그를 실시간 추천과 같은 지시문(`TagPrompt`)과 같은 경로(`DestinationTags`)로 만든다.

| 파일 | 내용 |
|---|---|
| `destination-tags.json` | 칸(여행지 × 출발 월)별 결과. 한 줄에 한 칸이다. 아래 두 파일은 이 파일에서 만든다 |
| [`V35__destination_profile_seed_v3.sql`](../src/main/resources/db/migration/V35__destination_profile_seed_v3.sql) | `destination_profile`에 넣는 태그 버전 3의 SEEDED 행(Flyway 마이그레이션, `DestinationSeedRun.SQL`). 버전 1과 2는 V14와 V15가 넣었다. 별칭 키마다 한 행(30곳 × 12개월, 1,116행)이고 같은 키가 있으면 GENERATED 행도 덮는다. `reviewed_at`은 그 여행지의 검토일이다 |
| `destination-reviews.json` | 여행지별 검토일(T08). 다시 만들어도 남는다 |
| [`docs/plan/ai-destination-tags.md`](../../docs/plan/ai-destination-tags.md) | 사람이 여행지마다 12개월을 훑어 보는 검토 표(T08) |

적재 SQL은 생성 코드가 Flyway 마이그레이션으로 바로 쓰므로, 배포하면 운영 DB에 들어간다. 검토일은 여행지 단위로 `destination-reviews.json`(`{"제주": "2026-12-22"}`)에 적고, 생성 코드가 이 파일을 읽어 그 여행지 행의 `reviewed_at`에 넣는다. 검토일이 없는 여행지는 넣지 않는다. 마이그레이션은 손으로 고치지 않는다. `./gradlew check`가 마이그레이션이 JSON과 검토일로 다시 만든 것과 같은지 본다(`SeedOutputsTest`).

V14가 main에 들어간 뒤 태그나 검토일을 고치면 V14는 그대로 두고, `DestinationSeedRun.SQL`을 다음 번호의 새 파일로 바꿔 다시 만든다. 모든 행을 같은 키로 덮으므로 바뀐 칸만 바뀐다. 다만 여행지나 별칭 키를 목록에서 빼면 앞서 넣은 그 키의 SEEDED 행은 남는다. 이때는 그 키의 행을 지우는 마이그레이션을 따로 손으로 쓴다(생성한 파일에 덧붙이면 `SeedOutputsTest`가 실패한다).

## 만들기

`backend/.env`(`OPENAI_BASE_URL`·`OPENAI_API_KEY`·`PACKING_MODEL`)를 불러온 셸에서 돌린다. 키는 출력하지 않는다. Docker가 필요하다(실행마다 새 Testcontainers DB라 예전 캐시에 적중하지 않는다).

```bash
cd backend
set -a; source .env; set +a
SEED_RUN=true ./gradlew test --tests '*DestinationSeedRun' --rerun
```

Gradle은 환경 변수와 JSON을 테스트 입력으로 보지 않아 `--rerun` 없이는 두 번째 실행을 건너뛴다.

- 칸마다 한 번씩 순서대로 부르고 호출 사이에 1초 쉰다(`SEED_INTERVAL_MS`). 서버 사용자 요청이 아니라 계정당 분당 횟수 제한은 거치지 않는다. 한 번에 8초까지 기다린다.
- 칸마다 JSON에 저장한다. 실패한 칸이 있거나 중간에 끊기면 같은 명령을 다시 돌린다. 성공한 칸은 다시 부르지 않는다.
- GMS가 429(할당량)를 주거나 키가 없으면 남은 칸을 부르지 않고 멈춘다. 멈췄거나 성공하지 못한 칸이 남으면 테스트가 실패하고, 실패 메시지에 호출 수·실패 수·걸린 시간이 나온다.
- `SEED_ONLY=제주,괌`이면 그 여행지만 돌린다(대표 이름만, 목록에 없는 이름이면 멈춘다). 나머지 여행지의 결과는 그대로 둔다.
- 여행지 목록을 바꾸면 JSON에서 그 여행지 줄을 지우고 다시 돌린다. 검토(T08)를 마친 JSON은 태그 버전(`TagPrompt.TAG_VERSION`)을 올려도 지우지 않는다. 버전을 올리면 위처럼 다음 번호의 마이그레이션으로 다시 만들어 그 버전의 SEEDED 행을 넣는다. 바꾼 지시문은 아래 평가로 잰다.
- 모든 칸이 성공한 상태에서 돌리면 부르지 않고 표와 마이그레이션만 다시 만든다. 이때는 키가 없어도 되지만 `PACKING_MODEL`은 넣어야 표의 모델 칸이 비지 않는다. 검토에서 태그를 고칠 때는 JSON의 그 칸을 고치고 이렇게 다시 만든다.

## 지시문 평가

지시문을 바꾸면 검토한 `destination-tags.json`을 정답으로 일치율을 잰다(BE #318). 서비스와 같은 요청으로 30곳 × 12개월을 평가하되, DB 조회와 다른 달 태그 병합을 건너뛴다. 기존 19개 태그만 비교한 점수와 지역 특성을 포함한 24개 태그 점수를 따로 표시한다. 버전 2의 결과는 병합을 거쳤으므로 고정 태그 일관성을 직접 비교할 수 없다.

```bash
cd backend
set -a; source .env; set +a
TAG_EVAL=true ./gradlew test --tests '*DestinationTagsEvalRun' --rerun
```

| 파일 | 내용 |
|---|---|
| `eval/destination-tags-v1.json` | 태그 버전 1 지시문의 결과(#301, 검토 전) |
| `eval/destination-tags-v2.json` | 버전 2의 저장 결과(gpt-5.4-nano) |
| `eval/destination-tags-v2-first.json` | 버전 2의 첫 실행 결과. 평가 코드는 읽지 않는다 |
| `eval/destination-tags-v<버전>.json` | 지금 지시문의 결과. 버전 3의 결과 파일은 아직 없다. 성공한 칸은 다시 부르지 않는다 |
| `eval/agreement.md` | 칸 전체·늘 붙는 태그·달마다 태그 일치율과 늘 붙는 태그가 12개월 같은 여행지 수 |

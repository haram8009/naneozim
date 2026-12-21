# 미리 만든 여행지 태그

AI·T 작업표 [T07](../../docs/plan/ai-packing-wbs.md)의 산출물이다. [미리 만들 여행지 30곳](../../docs/plan/ai-destinations.md) × 12개월의 태그를 실시간 추천과 같은 지시문(`TagPrompt`)과 같은 경로(`DestinationTags`)로 만든다.

| 파일 | 내용 |
|---|---|
| `destination-tags.json` | 칸(여행지 × 출발 월)별 결과. 한 줄에 한 칸이다. 아래 두 파일은 이 파일에서 만든다 |
| `destination_profile.sql` | `destination_profile`에 넣을 SEEDED 행. 별칭 키마다 한 행이고 같은 키가 있으면 덮는다. `reviewed_at`은 비어 있다 |
| `destination-reviews.json` | 여행지별 검토일(T08). 다시 만들어도 남는다 |
| [`docs/plan/ai-destination-tags.md`](../../docs/plan/ai-destination-tags.md) | 사람이 여행지마다 12개월을 훑어 보는 검토 표(T08) |

SQL은 Flyway 경로(`src/main/resources/db/migration`) 밖에 두어 아직 운영 DB에 들어가지 않는다. 사람이 검토(T08)한 뒤 새 번호의 마이그레이션으로 옮긴다. 검토일은 여행지 단위로 `destination-reviews.json`(`{"제주": "2026-12-22"}`)에 적는다. 태그 JSON을 다시 만들어도 남는다. SQL을 손으로 고치면 다시 만들 때 사라지므로, 생성 코드가 이 파일을 읽어 `reviewed_at`에 넣는다(BE #311). 그 전까지 SQL의 `reviewed_at`은 비어 있다. 12/21 검토(T08)로 JSON의 태그를 고쳤으므로([검토 규칙](../../docs/plan/ai-destination-review.md)), 검토 표와 SQL은 #311에서 JSON으로 다시 만들 때까지 고치기 전 값이다.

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
- 여행지 목록을 바꾸면 JSON에서 그 여행지 줄을 지우고 다시 돌린다. 태그 버전(`TagPrompt.TAG_VERSION`)을 올리면 JSON을 지우고 모두 다시 만든다.
- 모든 칸이 성공한 상태에서 돌리면 부르지 않고 표와 SQL만 다시 만든다. 검토에서 태그를 고칠 때는 JSON의 그 칸을 고치고 이렇게 다시 만든다.

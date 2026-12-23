# 이름 매칭 후보 평가

AI·N 작업표 [N04](../../docs/plan/ai-packing-wbs.md)의 산출물이다. [평가셋 20건](../../docs/plan/ai-catalog-eval.md)을 짐 추가·수정 화면과 같은 경로(`ItemAnalyses` → `ItemEstimates` → `ModelCaller` → `ResponsesClient`)로 부르고, [채점 기준](../../docs/plan/ai-catalog-eval.md#채점)대로 맞음·틀림을 매긴다.

| 파일 | 내용 |
|---|---|
| `catalog-results.json` | 건별 응답(상태, 후보, 주의 품목, keepsDetail)과 토큰·지연. 한 줄에 한 건이다 |
| [`docs/plan/ai-catalog-eval.md`](../../docs/plan/ai-catalog-eval.md) '결과' 절 | 위 JSON에서 만든 표와 채점, 1회 비용 |

## 돌리기

`backend/.env`(`OPENAI_BASE_URL`·`OPENAI_API_KEY`·`PACKING_MODEL`)를 불러온 셸에서 돌린다. 키는 출력하지 않는다. Docker가 필요하다(실행마다 새 Testcontainers DB이고, 건마다 최근 결과를 비워 앞 회차 결과에 적중하지 않는다).

```bash
cd backend
set -a; source .env; set +a
EVAL_RUN=true ./gradlew test --tests '*CatalogEvalRun' --rerun
```

- 20건을 10번 돌려 합친 정답률로 판정한다([log 12/23](../../docs/decisions/log.md#2026-12-23)). 한 회차 안에서 4건씩 함께 부르고, 모두 200번이라 몇 분 걸린다. 서버 사용자 요청이 아니라 멤버·동의 확인, 횟수·예산 제한, 반입 판정은 거치지 않는다. 한도나 키 문제로 실패하면 바로 멈추고 결과를 쓰지 않는다. 운영 키로 돌리지 않는다. 시간 제한은 화면에서 이름 하나를 분석할 때와 같은 6초다.
- 부를 때마다 JSON과 문서의 결과 절을 덮어쓴다. 기준을 넘지 못하면 테스트가 실패하고 실패 메시지에 점수가 나온다.
- `EVAL_RUN=report`이면 부르지 않고 JSON으로 결과 절만 다시 만든다.
- 비용은 [설계 6장](../../docs/plan/ai-packing.md#6-비용과-검증) 단가표로 응답이 온 호출의 평균 토큰을 곱해 계산한다.

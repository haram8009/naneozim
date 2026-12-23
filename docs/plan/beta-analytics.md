# 베타 이벤트 계약과 평가 방법

[기획](../product/beta-plan.md) · [설문](../product/beta-survey.md) · [실행표 W2~W6](https://github.com/haram8009/naneozim/issues/359)

## W3 이벤트 계약 초안

`BetaEvent`는 아래 이름과 가명 actorId, 선택 가명 groupId, 역할, REAL/DEMO, 버전, 화면 코드, 결과 코드만 받는 판별 유니온이다. 내부 검증은 별도 프로젝트다. 입력 원문·기기 고유 식별자·정확한 일정·금액·초대 URL·쿠키·네트워크 본문은 금지한다. 로그인 전에는 동의한 세션 안에서만 연결한다. 기본 SDK 속성도 실제 송신 내용을 검사한다.

| 사건명 | 단 한 번 기록하는 시점 |
|---|---|
| visit, install_help, standalone_open | 세션 첫 진입, 안내 직접 열기, 독립 실행 첫 화면 |
| invite_view, login_start, login_result, join_saved, trip_saved, invite_share | 미리보기 노출, 인증 출발·귀환, 참여·생성 성공, 공유 시도 |
| suggestion_shown, suggestion_saved | 목록 표시, 추천을 직접 고른 채 저장 성공. 기본 체크만 저장한 경우 구별 |
| match_requested, match_chosen, match_saved | 동의 후 직접 요청, 후보 선택, 최종 저장 |
| item_added, item_edited, self_assigned, item_checked, list_confirmed | 본인이 직접 수행한 변경의 서버 성공. 자동 생성·재전송·폴링 제외 |
| distribution_ready, distribution_preview, distribution_applied, reassigned | 실행 가능 최초 진입, 유효 미리보기, 적용 성공, 이후 직접 담당 변경 |
| baggage_saved, expense_saved, settlement_view, feedback_saved, error_seen | 허용량·지출 저장, 정산 최초 조회, 의견 저장, 허용한 오류 코드만 |

추천 출처(검토·신규·캐시·실패)는 서버 집계로 확인한다. 클라이언트가 READY만으로 출처를 유추하지 않는다. ID 연계 없이 직접 제출한 설문과 관찰을 별도 근거로 보관한다. 선택 동의가 없는 사람을 실적 0으로 세지 않는다.

## 선택 분석 검증 (#345)

- 배포 전에는 `POSTHOG_KEY`를 비워 둔다. 운영에 켜기 전에 처리방침에 수탁자·이전·보관·삭제 절차를 반영하고 안내한다. 테스트는 미국 프로젝트의 공개 수집 키만 검증 환경에 설정한다. 개인 API 키는 넣지 않는다. 운영과 같은 키는 검증 배포가 거부한다.
- 내 계정에서 이용 분석을 켜고 끈다. 동의한 탭에서만 가명과 사건명, 품목 작성 시간(초)을 보내며 철회·로그아웃·탈퇴하면 식별 상태를 지운다. 정산 조회와 지출·의견 저장은 현재 페이지 실행 중 방 또는 멱등키별로 중복을 제외한다. 이 키들은 보내지 않는다.
- 후속 화면은 `trackPacking(event, operation)`을 쓴다. operation은 재시도 시 유지하는 로컬 키다. S27은 자동 조회·노출·직접 선택을 각각 suggestion_requested·suggestion_shown·suggestion_chosen으로 나누고, `useRecommendations.decide(rows)` 성공 시 SAVE가 있으면 suggestion_saved를 보낸다. 후보 저장률은 선택과 저장 수를 비교한다.
- 현재 분배·사진 화면은 연결 전이다. 실행 가능·미리보기·적용·재배정과 사진 적용은 실제 결과가 있을 때 연결한다. 사진당 성공 수와 역할·그룹별 지표는 수집하지 않으며 0으로 해석하지 않는다.

### 동의 표본 집계식

같은 프로젝트에서 같은 기간(시작 포함, 끝 제외)에 동의 후 보낸 사건만 쓴다. `N(e)`는 중복을 걸러 보낸 사건 e의 건수다. 분모가 0이거나 화면 연결 전이면 미판정이다. 평균은 숫자 값이 있는 사건만 쓰고 0은 포함한다.

| 지표 | 식 |
|---|---|
| 평균 작성 시간(초) | `AVG(item_added.durationSeconds)` |
| 후보 저장률(%) | `100 × N(match_saved) / N(match_chosen)` |
| 적용한 사진당 성공 체크 수 | `AVG(photo_applied.checkedCount)` |
| 추가 100건당 수정·삭제 건수 | 각각 `100 × N(item_edited) / N(item_added)`, `100 × N(item_deleted) / N(item_added)`. 반복 수정이 있으면 100을 넘을 수 있다 |

## 판정과 회귀 예시

- 동행자 직접 행동은 본인 추가·수정·선택 저장·직접 맡기·체크 중 하나 이상이다. 사람마다 방별 1회만 센다. 방장 제외 3/5 + 방장 부담 감소면 성공, 2/5 또는 부담 동일이면 실패다. 불완전한 관측은 방장 설문으로 보완하고 근거 부족은 미판정이다.
- 독립 그룹당 첫 실제 완료 여행 하나를 집계한다. 성공 S, 실패 F, 미판정 U, 총 N=S+F+U. N<5는 보류, S/N≥0.6은 수치 충족, (S+U)/N<0.6은 미달, 그 외 추가 확인이다. 3/5는 충족, 3/6은 미달(미판정 0), 2성공·2실패·1미판정은 보류다. 같은 동행팀의 재시험은 따로 기록한다.
- 초대 참여 80%, 공용 배정 90%, 이틀 재사용은 보조 지표다. 미리보기 방문과 초대 인원은 분리한다. K5는 유효 미리보기를 본 고유 방 중 적용한 고유 방의 비율이다. 재배정 이유·추천 유지 여부는 인터뷰로 확인한다.
- 모의팀 생성·참여 90%, 분배·정산·무도움 핵심 완료 80%, 편의성 평균 4/5. 기회를 준 역할·팀 기준으로 미시도도 남긴다. 20방 미만은 원수와 사례를 병기한다. 사용성 미달 시 UX 수정 후 재검증한다.

## Discord 의견 알림

기존 인프라 장애 알림은 그대로 둔다. 의견 전용 웹후크는 기본으로 꺼져 있다. 서버는 `FEEDBACK_DISCORD_WEBHOOK_URL`과 `FEEDBACK_DISCORD_ENABLED=true`를 읽는다. 현재 검증 배포는 이 두 변수를 허용하지 않는다. #350의 배포 설정에서 운영·검증 채널 분리를 확인한 뒤에만 켠다. 배포용 웹후크를 재사용하지 않는다.

운영자가 P0로 판단하면 해당 의견 ID를 바인딩해 다음 SQL을 실행한다. 변경된 행이 0개라면 이미 표시했거나 삭제된 의견이다.

```sql
UPDATE feedback SET p0_alert = 'PENDING' WHERE id = :id AND p0_alert IS NULL;
```

작업은 실행을 마친 뒤 10초 후에 다시 확인한다. P0 대기 건수를 먼저 알린다. 일일 보고는 한국 시간 전날 0시부터 오늘 0시 전까지 접수된 의견 중 집계 시점에 남은 건수를 승인 여부와 무관하게 보낸다. 두 메시지 모두 내용이나 식별자는 보내지 않는다.

전송 실패 시 해당 알림만 다시 시도한다. 일일 보고는 전날분만 다루므로 하루 이상 중단되면 누락된 날짜를 확인한다. Discord가 수신한 뒤 응답이 끊기거나 DB 커밋이 실패하면 같은 알림이 다시 올 수 있다.

## Sheets 운영

Dashboard, Groups, Feedback, Survey_Real, Survey_Demo, Interview, Insights, Weekly 탭을 사용한다. 운영자만 편집하며 연락처는 별도 접근 권한으로 둔다. 분류·심각도·상태·중복 대표 ID·담당·버전·승인된 이슈 링크를 관리한다. 사용자가 입력한 글은 검토 후 요약만 RAW 값으로 쓴다. 삭제 요청 때 DB·재시도 대기열·시트·연락처·분석 사본을 대조해 재생성을 막는다. 익명 설문은 개인을 역추적하지 않는다.

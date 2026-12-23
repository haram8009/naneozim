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

## 판정과 회귀 예시

- 동행자 직접 행동은 본인 추가·수정·선택 저장·직접 맡기·체크 중 하나 이상이다. 사람마다 방별 1회만 센다. 방장 제외 3/5 + 방장 부담 감소면 성공, 2/5 또는 부담 동일이면 실패다. 불완전한 관측은 방장 설문으로 보완하고 근거 부족은 미판정이다.
- 독립 그룹당 첫 실제 완료 여행 하나를 집계한다. 성공 S, 실패 F, 미판정 U, 총 N=S+F+U. N<5는 보류, S/N≥0.6은 수치 충족, (S+U)/N<0.6은 미달, 그 외 추가 확인이다. 3/5는 충족, 3/6은 미달(미판정 0), 2성공·2실패·1미판정은 보류다. 같은 동행팀의 재시험은 따로 기록한다.
- 초대 참여 80%, 공용 배정 90%, 이틀 재사용은 보조 지표다. 미리보기 방문과 초대 인원은 분리한다. K5는 유효 미리보기를 본 고유 방 중 적용한 고유 방의 비율이다. 재배정 이유·추천 유지 여부는 인터뷰로 확인한다.
- 모의팀 생성·참여 90%, 분배·정산·무도움 핵심 완료 80%, 편의성 평균 4/5. 기회를 준 역할·팀 기준으로 미시도도 남긴다. 20방 미만은 원수와 사례를 병기한다. 사용성 미달 시 UX 수정 후 재검증한다.

## Sheets 운영

운영자는 원문에서 개인·여행 정보와 인증정보를 빼고 직접 요약한다. 사진, 인식 원문, 개인 품목명을 포함하지 않는다. 아래 SQL의 두 매개변수에 검토한 요약과 의견 ID를 바인딩하고 변경이 한 행인지 확인한다.

```sql
UPDATE feedback SET approved_summary = :summary, sync_status = 'APPROVED'
WHERE id = :id AND sync_status = 'PENDING';
```

전송기는 의견 ID와 승인한 요약만 사용한다. 전송이 끊기면 다음 실행에서 시트에 같은 ID가 있는지 먼저 확인한다. 전송 중이나 재시도 대기 중에는 요약을 바꾸지 않는다. 삭제 요청은 [사본 정리 절차](privacy-beta.md)에 따라 전송을 멈추고 DB와 시트를 함께 확인한다. 운영 전송 전에는 처리방침에 업체를 추가하고 7일 전에 알린다.

Discord 일일 보고는 한국 시간 전날 0시부터 오늘 0시 전까지 접수한 의견을 승인·전송 여부와 관계없이 센다. 기존 인프라 장애 알림을 유지하고, 운영자가 P0로 판정한 의견은 일일 보고와 별도로 즉시 알린다. 내용과 식별자는 보내지 않는다.

Dashboard, Groups, Feedback, Survey_Real, Survey_Demo, Interview, Insights, Weekly 탭을 사용한다. 운영자만 편집하며 연락처는 별도 접근 권한으로 둔다. 분류·심각도·상태·중복 대표 ID·담당·버전·승인된 이슈 링크를 관리한다. 사용자가 입력한 글은 검토 후 요약만 RAW 값으로 쓴다. 삭제 요청 때 DB·재시도 대기열·시트·연락처·분석 사본을 대조해 재생성을 막는다. 익명 설문은 개인을 역추적하지 않는다.

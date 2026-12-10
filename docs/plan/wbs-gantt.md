# 나눠짐 12/18 출시 WBS와 간트 차트

2026년 12월 18일 출시 목표를 기준으로 작성했다. 두 계정이 같은 여행방에 모여 짐을 확정하고 공용 짐을 나눈 뒤, 각자 짐을 챙기고 함께 쓴 돈을 정산하는 범위다. A는 프론트엔드, B는 백엔드·인프라를 맡고, 통합 QA는 함께 한다. [스프린트 계획](sprint-plan.md) · [기술 스택과 분담](tech-stack.md)

마감일·이슈 배정·진행 상태의 기준은 GitHub 이슈와 마일스톤이다. 이 문서의 WBS는 해당 이슈를 기능별로 묶고, 간트 차트는 기존 마일스톤과 스프린트의 작업 구간을 보여준다. [GitHub 마일스톤](https://github.com/haram8009/naneozim/milestones)

## WBS

| WBS | 작업 | 완료 기준 | 선행 WBS | GitHub 이슈 (상위 / FE / BE) |
|---|---|---|---|---|
| **1** | **출시 기반** | | | |
| 1.1 | 프론트 개발 환경·화면 뼈대, DB·세션·카카오 로그인·배포 | 배포 주소에서 카카오톡 인앱 브라우저 로그인 성공 | — | [#2], [#15], [#19] |
| **2** | **여행방과 참여** | | | |
| 2.1 | 여행방 만들기 (S1) | 출발일을 검증하고 생성된 방과 D-day를 보여준다 | 1.1 | [#5], [#18], [#22] |
| 2.2 | 링크 공유와 초대 참여 (S2·S3) | 초대받은 사람이 미리보기 → 로그인 → 이름 입력 → 여행 상세까지 진입하고 인원 상한 6명이 적용된다 | 2.1 | [#6], [#23], [#24] |
| **3** | **짐 목록·확정·담당·체크** | | | |
| 3.1 | 기본 짐 목록과 편집 (S5) | 국내·국제 기본 목록을 불러오고 짐을 추가·수정·삭제할 수 있다 | 2.1 | [#3], [#16], [#20] |
| 3.2 | 개인 짐 공개 설정 (S17) | 선택한 개인 짐만 공개하고 비공개 짐 상세는 타인 API 응답에서 제외한다 | 3.1 | [#7], [#25], [#26] |
| 3.3 | 수하물 허용량 직접 입력 (S18) | 기내·위탁 허용량과 가방 무게를 입력하고, 항공편 없음과 홈 가방 막대가 동작한다 | 2.1 | [#8], [#27], [#28] |
| 3.4 | 짐 확정·무게·반입 검사 (S19·S10·SP3) | 허용량을 기준으로 초과 여부를 표시한다. 반입 검사 품목 10개를 판정하고 미등록 품목은 ‘확인 필요’로 표시한다 | 3.1, 3.3 | [#9], [#29], [#30] |
| 3.5 | 공용 짐 담당자 정하기 (S6) | 확정한 목록에서 담당자를 직접 선택·변경·취소하고 동시 요청에도 담당자는 한 명이다 | 3.4 | [#4], [#17], [#21] |
| 3.6 | 짐 챙기기와 진행률 (S8·S9) | 내 짐 체크, 필수 미체크 표시, 진행률, 5초 새로고침이 동작하며 타인의 세부 체크는 비공개다 | 3.2, 3.5 | [#10], [#31], [#32] |
| **4** | **지출·정산** | | | |
| 4.1 | 지출 등록·수정·삭제 (S11·S12) | 함께 낼 사람을 지정하고, 등록자나 방장이 수정·삭제할 수 있다. 동시 수정 충돌을 안내한다 | 2.2 | [#12], [#35], [#36] |
| 4.2 | 공용 짐 구매 지출 (S21) | ‘새로 사야 해요’로 표시하고 ‘샀어요’로 공동 지출을 한 건만 등록한다 | 3.1, 4.1 | [#11], [#33], [#34] |
| 4.3 | 정산 계산과 송금 목록 (S13) | 낸 돈·써야 했던 돈·차액과 송금 목록을 표시하고, 차액 합계가 0이다 | 4.1, 4.2 | [#13], [#37], [#38] |
| **5** | **통합 QA·출시** | | | |
| 5.1 | 통합 QA·운영 확인·배포 | 모바일 카카오 진입, 3계정 전체 흐름, 개인정보 비노출, 담당자 동시성, 정산 검증을 통과한다. 개인정보 처리방침과 데이터 삭제 요청 연락처를 확인한 뒤 배포한다 | 1~4 | [#14] |

선행 WBS는 기능 **통합 완료**에 필요한 조건이다. 프론트는 OpenAPI 타입과 MSW로 화면을 먼저 개발할 수 있고, 백엔드도 테스트 멤버나 테스트 데이터로 구현을 병행할 수 있다. 정산 계산 함수와 체크 API는 테스트 데이터로 먼저 시작할 수 있다. [스프린트 계획](sprint-plan.md) · [테스트 시나리오](../product/test-scenarios.md)

## 간트 차트

`■`는 계획된 작업 구간, `↪`는 다음 주로 이월, `◆`는 목표일이다. 날짜는 스프린트 구간 단위로 표시했다. 칸 너비는 날짜 수와 비례하지 않는다.

| WBS · 작업 | 12/1–4<br>1주 | 12/7–11<br>2주 | 12/14–16<br>3주 | 12/17–18<br>QA·출시 |
|---|:---:|:---:|:---:|:---:|
| 1.1 출시 기반 | ↪ | ■ | | |
| 2.1–2.2 방 만들기·초대 참여 | | ■ | | |
| 3.1 기본 짐 목록 | ↪ | ■ | | |
| 3.2–3.4 공개 설정·허용량·짐 확정 | | ■ | | |
| 3.5 공용 짐 담당자 | | ■ | | |
| **같은 방에서 짐 확정·분담** | | **◆ 12/11** | | |
| 3.6 짐 챙기기·진행률 | | | ■ | |
| 4.1–4.3 지출·구매 지출·정산 | | | ■ | |
| **기능 동결** | | | **◆ 12/16** | |
| 5.1 통합 QA·배포 | | | | ■ |
| **출시** | | | | **◆ 12/18** |

공용 짐 담당자 기능은 기존 계획에서 1주 차에 착수하도록 잡혀 있었다. 표의 2주 차 막대는 현재 GitHub 마일스톤의 완료 목표를 표시한다. 자동 분배, 항공사 기본 허용량, 여행 정보 수정은 후속 범위다. [스프린트 계획](sprint-plan.md)

### 진행 상태와 점검일

- **12/10 기준:** 프론트 개발 환경·CI·API 모킹은 `main`에 병합됐다. 백엔드 기반과 카카오 로그인 PR은 열려 있다. GitHub 마일스톤에는 2주 작업 24개, 기능 동결 12개, 출시 1개가 열려 있다. 이 건수에는 상위 스토리와 FE·BE 하위 이슈가 모두 포함된다. [프론트 #44](https://github.com/haram8009/naneozim/pull/44) · [백엔드 기반 #46](https://github.com/haram8009/naneozim/pull/46) · [카카오 로그인 #47](https://github.com/haram8009/naneozim/pull/47) · [마일스톤](https://github.com/haram8009/naneozim/milestones)
- **12/14:** 짐 확정 완료와 정산 함수·체크 API 착수를 확인한다. 충족하지 못하면 반입 검사 판정 범위를 예시 5개로 줄인다.
- **12/15:** 정산 테스트를 확인한다. 통과하지 못하면 송금 목록을 빼고 낸 돈·써야 했던 돈·차액을 유지하는 안을 적용한다.
- **12/18 오전:** 출시 조건을 확인한다. 개인정보 노출을 비롯해 출시 조건을 충족하지 못하면 출시를 미룬다. [스프린트 계획](sprint-plan.md)

스프린트 전체 추정은 **21.5인일**, 가용량은 **19.6인일**로 **1.9인일 초과**다. 이는 12/1~18 전체의 기존 추정이다. 12/10 시점의 잔여 작업량과 FE·BE별 공수는 별도 추정이 필요하다. [스프린트 계획](sprint-plan.md)

[#2]: https://github.com/haram8009/naneozim/issues/2
[#3]: https://github.com/haram8009/naneozim/issues/3
[#4]: https://github.com/haram8009/naneozim/issues/4
[#5]: https://github.com/haram8009/naneozim/issues/5
[#6]: https://github.com/haram8009/naneozim/issues/6
[#7]: https://github.com/haram8009/naneozim/issues/7
[#8]: https://github.com/haram8009/naneozim/issues/8
[#9]: https://github.com/haram8009/naneozim/issues/9
[#10]: https://github.com/haram8009/naneozim/issues/10
[#11]: https://github.com/haram8009/naneozim/issues/11
[#12]: https://github.com/haram8009/naneozim/issues/12
[#13]: https://github.com/haram8009/naneozim/issues/13
[#14]: https://github.com/haram8009/naneozim/issues/14
[#15]: https://github.com/haram8009/naneozim/issues/15
[#16]: https://github.com/haram8009/naneozim/issues/16
[#17]: https://github.com/haram8009/naneozim/issues/17
[#18]: https://github.com/haram8009/naneozim/issues/18
[#19]: https://github.com/haram8009/naneozim/issues/19
[#20]: https://github.com/haram8009/naneozim/issues/20
[#21]: https://github.com/haram8009/naneozim/issues/21
[#22]: https://github.com/haram8009/naneozim/issues/22
[#23]: https://github.com/haram8009/naneozim/issues/23
[#24]: https://github.com/haram8009/naneozim/issues/24
[#25]: https://github.com/haram8009/naneozim/issues/25
[#26]: https://github.com/haram8009/naneozim/issues/26
[#27]: https://github.com/haram8009/naneozim/issues/27
[#28]: https://github.com/haram8009/naneozim/issues/28
[#29]: https://github.com/haram8009/naneozim/issues/29
[#30]: https://github.com/haram8009/naneozim/issues/30
[#31]: https://github.com/haram8009/naneozim/issues/31
[#32]: https://github.com/haram8009/naneozim/issues/32
[#33]: https://github.com/haram8009/naneozim/issues/33
[#34]: https://github.com/haram8009/naneozim/issues/34
[#35]: https://github.com/haram8009/naneozim/issues/35
[#36]: https://github.com/haram8009/naneozim/issues/36
[#37]: https://github.com/haram8009/naneozim/issues/37
[#38]: https://github.com/haram8009/naneozim/issues/38

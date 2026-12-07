---
target: [확정] 화면 전체 (layout·typeset·colorize 포함)
p3_count: 0
url: "https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=55-635"
pr: 
title: "Screens · 작업 중 [확정] 전체"
total_score: 29
max_score: 40
na_heuristics: 
p0_count: 0
p1_count: 1
p2_count: 4
heuristics: [{"n":1,"score":2},{"n":2,"score":3},{"n":3,"score":3},{"n":4,"score":3},{"n":5,"score":3},{"n":6,"score":3},{"n":7,"score":3},{"n":8,"score":3},{"n":9,"score":3},{"n":10,"score":3}]
target_identity: "url:https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI"
timestamp: 2026-12-07T05-47-20Z
slug: www-figma-com-design-oun8wsybukvfrbbqhu7y7t-uxui
---
⚠️ DEGRADED: single-context (대상이 Figma 프레임이라 detector가 읽을 웹 코드가 없음. 디자인 리뷰만 이 컨텍스트에서 실행)

대상: `Screens · 작업 중`의 `[확정]` 화면 54장(시안 보드 2장, 보관 섹션의 v2 전체 화면 6장, 318:2223 제외). 렌즈: critique + layout · typeset · colorize.

## Design Health Score

| # | Heuristic | Score | Key Issue |
|---|---|---|---|
| 1 | Visibility of System Status | 2 | 홈 멤버 카드의 빨간 `!`는 여전히 뜻이 없고, 검은 가방 막대가 무엇을 채우는지 모호 |
| 2 | Match System / Real World | 3 | 질문형 라벨, 기내·위탁·몸에 지님이 실제 말투 |
| 3 | User Control and Freedom | 3 | 내 짐 수정·삭제, 확정 취소, 그대로 확정 후 나중에 고치기까지 생김 |
| 4 | Consistency and Standards | 3 | 종류별/가방별만 알약 버튼, 나머지 선택은 세그먼트. 읽기 전용 지출 상세 입력칸이 편집 가능해 보임 |
| 5 | Error Prevention | 3 | 위탁 불가 경고, 확인할 짐 시트, 금액 범위, 확정 풀림 안내 |
| 6 | Recognition Rather Than Recall | 3 | 담당 없음의 점선 + 동그라미에 글자가 없음 |
| 7 | Flexibility and Efficiency | 3 | 가방 사이 끌어 옮기기, '기내로' 한 번에 고치기 |
| 8 | Aesthetic and Minimalist Design | 3 | 대체로 정돈. 홈 멤버 카드만 촘촘 |
| 9 | Error Recovery | 3 | 동시 수정 충돌·금액 오류가 원인과 다음 행동을 말함 |
| 10 | Help and Documentation | 3 | 정산 용어 설명, 버튼 아래 결과 안내 |
| **Total** | | **29/40** | **Good** |

## Design Specificity Verdict

규칙(기내/위탁/몸에 지님, 반입 검사, 공개/비공개, 구매 지출, 확정)은 이 제품만의 것이고, 질문형 라벨과 결과를 미리 말하는 버튼 아래 문구가 목소리를 만든다. 겉모습은 여전히 범용 앱 문법이며 이 제품다운 순간은 초대 카드 일러스트 하나. Operate 화면이라 절제는 맞다. 확정이라는 끝 순간에 색·형태 보상이 없어 브랜드가 드러날 자리를 놓친다.
Deterministic scan: 해당 없음(코드 없음). 대신 Figma 노드 29장 집계: 글자 872개 중 76개가 글자 스타일 없음, 글자 크기 13단계(12·13·14·15·16·17·18·20·22·24·26·30·40), 변수 없는 색은 초대 일러스트·로고뿐.

## Overall Impression

12/05의 P1 세 개(흐름 빈 단계, 내 짐 두 장 불일치, 경비 금액·칩 오류)는 모두 풀렸다. 이제 흐름은 끝까지 간다. 남은 문제는 '한눈에'라는 약속이 걸린 홈 멤버 카드와, 1px 간격으로 붙은 글자 크기 때문에 흐려지는 위계다.

## What's Working

- 공용 짐 수정 · 지출 있음 · 다른 멤버(1096:12758): 막힌 버튼 + 이유 + 누구에게 말할지까지 한자리에
- 목록 확정 · 확인할 짐 시트(1094:17229): 문제 짐과 이유를 줄로, '그대로 확정'으로 막지 않음
- 삭제 확인 문구가 결과를 말함: '담당자는 시온이에요', '구매 지출 30,000원도 함께 지워져요'
- 지출 추가: 결제자 single 채움 칩과 나눌 사람 multi 테두리 칩이 구분되고 '남는 1원은 시온'까지

## Priority Issues

1. [P1] 홈 멤버 카드가 '누가 준비됐는지 한눈에'를 못 한다 — `!`는 뜻이 없고, '5/9'와 '55%'가 같은 말, 검은 가방 막대가 파란 진행 막대보다 무겁고 '74% 남음'인데 74%가 채워짐. Fix: 막대 하나(챙김) + 상태 한 줄('확정 전 · 4개 남음' / '필수 짐 1개 안 챙김'), 가방 여유는 글자로 내리거나 멤버 짐 화면으로. `/impeccable distill`
2. [P2] 초대 미리보기가 누가 왜 불렀는지 말하지 않는다 — 초대한 사람, 참여 인원, 여기서 할 일이 없고 카드 아래가 비어 있음. Fix: '시온 님이 초대했어요' + 멤버 아바타 줄 + 한 줄 설명. `/impeccable onboard`
3. [P2] 글자 크기가 12~17px에서 1px씩 붙어 위계가 굵기에만 기댐 — label 14 Bold, body 15 Medium, body-strong 16 Bold, 17 Bold가 섞여 폼 라벨과 값이 거의 같은 무게, 스타일 없는 글자 76개. Fix: 12/14/16/20/26/40 여섯 단계로 줄이고 스타일 매핑. `/impeccable typeset`
4. [P2] 상태 표시가 반대 신호를 준다 — '확정 전/확정함' 칩에 도움말 `?` 아이콘, 끌기 칸 '위탁 · 넣을 수 없어요 · 놓으면 경고'(못 넣는다면서 놓을 수 있음), 남의 공용 짐 체크 상자가 활성과 거의 같음, 읽기 전용 지출 상세 입력칸이 편집 칸 모양. Fix: 칩 아이콘을 상태 아이콘으로, '놓으면 경고'로 통일, 비활성 상자 제거, 읽기 전용은 테두리 없는 값. `/impeccable clarify`
5. [P2] 확정 묶음 안 낡은 조각 — 여행방 만들기 · 출발일 선택 중(468:5463)에 지운 '어떤 여행인가요?'와 빠진 국내/국제 안내, 내 짐 목록에 개인 짐 공개/비공개 표시 없음. Fix: 468:5463을 처음 진입 기준으로 다시 복제, 비공개 개인 짐 보조 글씨에 자물쇠. `/impeccable polish`

## Layout · Typeset · Colorize

- Layout: 홈 '공용 짐' 제목과 '3/8 챙김 + 추가'가 위쪽 정렬이라 기준선이 어긋남. 끌기 칸 '무게에서 빠져 / 요' 한 글자 줄바꿈. 내 짐 목록이 330px 아래에서 시작(5/9 큰 숫자 + 막대 + 내 가방 카드 + 정렬 토글).
- Typeset: 위 3번. 이 밖에 버튼 아래 안내 문장 끝 마침표가 화면마다 다름.
- Colorize: 팔레트는 절제되어 있고 brand 파랑이 '누를 수 있음/선택됨'을 일관되게 말한다. 하람 아바타가 brand 파랑과 같아 체크 상자 옆에서 '선택됨'처럼 읽힘. 확정함 칩이 확정 전과 같은 회색이라 끝 순간 보상이 없음 — brand-soft 채움이나 체크 아이콘.

## Persona Red Flags

- 방장 시온: 홈에서 하람 카드 `!`를 보고 무엇이 문제인지 알려면 카드를 눌러 들어가야 함. 검은 막대를 '준비 정도'로 오해.
- 동행자 준호(카톡 인앱 첫 방문): 초대 화면에서 누가 보냈는지 모름. 홈의 회색 체크 상자를 눌러도 아무 일 없음.
- 첫 사용자: '확정 전 ?'를 도움말 버튼으로 누름. 점선 + 동그라미가 담당 정하기인 줄 모름.

## Minor Observations

- 경비 지출 아이콘이 숙소·식사·교통 모두 같은 아이콘(만들어 둔 icon/meal·bed·train 미사용)
- 수하물 허용량 '위탁 가방 무게 (선택)' 칸의 뜻(빈 가방 무게)을 설명하는 줄이 없음
- 이름 입력 중복 오류가 다른 이름을 제안하지 않음

## Questions to Consider

- 홈 멤버 카드가 숫자를 보여 주는 대신 '누구에게 말을 걸어야 하나'만 보여 준다면?
- 목록 확정이 이 앱의 결승선이라면, 그 순간이 지금보다 기뻐야 하지 않나?

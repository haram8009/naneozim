---
target: [확정] 화면 전체
p3_count: 0
url: "https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=55-635"
pr: 
title: "Screens · 작업 중 [확정] 전체"
total_score: 25
max_score: 40
na_heuristics: 
p0_count: 0
p1_count: 3
p2_count: 2
heuristics: [{"n":1,"score":2},{"n":2,"score":3},{"n":3,"score":2},{"n":4,"score":2},{"n":5,"score":2},{"n":6,"score":3},{"n":7,"score":2},{"n":8,"score":3},{"n":9,"score":3},{"n":10,"score":3}]
target_identity: "url:https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI"
timestamp: 2026-12-05T16-45-23Z
slug: www-figma-com-design-oun8wsybukvfrbbqhu7y7t-uxui
---
⚠️ DEGRADED: single-context (대상이 Figma 프레임이라 detector가 읽을 웹 코드가 없음. 디자인 리뷰만 이 컨텍스트에서 실행)

대상: `Screens · 작업 중`의 `[확정]` 화면 전체(보관 섹션·시안 보드 제외). 여행방 만들기 v2, 초대 미리보기 A·B, 이름 입력 B, 홈 B2·J-A3·J-A3 펼침, 공용 짐 추가 C·수정·수정(변경 불가), 내 짐 보기 A 종류별·가방별, 내 짐 B 확정 후, 허용량 A·D, 목록 확정 C·D·F, 다른 멤버의 짐, 경비 A·B, 지출 추가 A·B, 지출 상세, 지출 삭제. 비교로 담당자 선택 A·내 짐 추가 A([확인 필요]).

## Design Health Score

| # | Heuristic | Score | Key Issue |
|---|---|---|---|
| 1 | Visibility of System Status | 2 | 홈 멤버 카드 4장 중 3장에 빨간 `!` 뱃지가 있는데 뜻을 알려주는 곳이 없다 |
| 2 | Match System / Real World | 3 | 질문형 라벨, 기내·위탁·몸에 지님 구분이 실제 말투와 같다 |
| 3 | User Control and Freedom | 2 | 내 짐 수정·삭제 확정 화면 없음. 공용 짐 수정에 삭제 없음 |
| 4 | Consistency and Standards | 2 | 내 짐 A(평소)·B(확정 후) 공개 표시·내 가방 칸 다름. 결제한 사람/나눌 사람 칩 같은 모양 |
| 5 | Error Prevention | 2 | 위탁 불가 보조배터리가 체크됨. 지출 추가 A 금액 오류. '지우기'가 brand 색 |
| 6 | Recognition Rather Than Recall | 3 | 공용 짐 줄에 담당자 이름·아바타가 붙어 있다 |
| 7 | Flexibility and Efficiency | 2 | 남의 공용 짐 체크 불가, 개인 짐은 전체 폼으로만 추가 |
| 8 | Aesthetic and Minimalist Design | 3 | 대체로 정돈. 홈 멤버 카드가 촘촘하다 |
| 9 | Error Recovery | 3 | 목록 확정 C의 원인+한 번에 고치기가 훌륭 |
| 10 | Help and Documentation | 3 | 필요한 자리에 짧은 안내 |
| **Total** | | **25/40** | **Acceptable** |

## Design Specificity Verdict

규칙은 이 제품만의 것(기내/위탁/몸에 지님, 반입 검사, 공개/비공개, 구매 지출)이지만 겉모습은 범용 앱 문법이다. 초대 카드 일러스트만 이 제품다운 순간. Operate 화면이라 절제는 맞지만 내 가방 칸·홈 체크 목록에서 브랜드를 더 낼 여지가 있다.
Deterministic scan: 해당 없음(코드 없음).

## Overall Impression

화면 하나하나는 단단하다. 문제는 `[확정]` 묶음이 12/18 흐름 전체를 잇지 못한다는 것: 참여, 담당 정하기, 내 짐 추가·수정에 확정 화면이 없고, 확정된 내 짐 두 장이 서로 다르다. 가장 큰 기회는 확정 세트의 구멍 메우기.

## What's Working

- 목록 확정 C(259:2121): 남은 일 수 제목, 줄마다 문제·위치·고치기 버튼, 통과 짐 접기
- 다른 멤버의 짐(456:5095): 공개한 짐 + 비공개 합계로 프라이버시 약속을 지킨다
- 질문형 라벨로 설명 없이 순서대로 채워진다

## Priority Issues

1. [P1] 확정 화면만으로는 12/18 흐름을 끝까지 못 간다 — 이름 입력·담당자 선택·내 짐 추가·내 짐 수정에 [확정] 없음. Fix: 핵심 흐름 4개 화면 흐름도에서 빈 단계 표시 후 한 번에 컨펌. `/impeccable shape`
2. [P1] 확정된 내 짐 두 장이 서로 다르고 공개/비공개가 사라졌다 — 보기 A(955:9598, 1017:11061)에 공개 표시 없음, B(80:1230)는 있음. 무선 고데기 기내/위탁 불일치. Fix: B를 A+확정 상태로 다시 만들고 개인 짐 보조 글씨에 자물쇠. `/impeccable harden`
3. [P1] 확정된 경비 화면의 금액·위험 표시 오류 — 지출 추가 A '1명당 16,000원'(실제 33,333), 결제자·나눌 사람 칩 동일, '지우기' brand 색, 지출 상세가 수정 폼처럼 보이나 삭제만. Fix: C안으로 교체, Select chip 적용, danger 색. `/impeccable clarify`
4. [P2] 홈 멤버 카드 신호 과다 — `!`·분수·상태·%·막대 두 개(방향 반대), B2는 옛 공용 짐 칸. Fix: 막대 하나+숫자 하나, `!` 대신 짧은 문장, B2를 J-A3 구조로. `/impeccable distill`
5. [P2] 공용 짐 체크 목록의 비활성 체크 상자가 거의 같아 보인다 — 공용 짐 수정 문구 '추가해요', 삭제 없음. Fix: 비활성 상자 제거/상태 글자, 문구 수정, 삭제 버튼. `/impeccable polish`

## Persona Red Flags

- 시온(방장): 점선 + 이후 화면 미확정, 세 카드의 `!` 원인을 카드를 열어야 앎
- 하람(동행자, 카톡 인앱): 초대 카드에 초대한 사람·멤버·서비스 설명 없음, 내 짐 추가 미확정, 무엇이 보이는지 모름
- Jordan(처음): '확정 전 ?' 설명 없음, '가방 74% 남음'의 기준 모호
- Casey(한 손): 13~14px 글자 링크, 같은 모양의 단일/복수 칩

## Minor Observations

- 체크된 보조배터리에 위탁 불가 경고
- 다른 멤버의 짐 합계 6.1 vs 6.7kg
- 경비 A 아이콘 세 개 동일(새 아이콘 미적용)
- 수정 화면 이름 칸 포커스 기본
- 내 짐 추가 경고가 올바른 위치를 말하지 않음

## Questions to Consider

- 12/18 확정을 화면 묶음이 아니라 번호 붙은 흐름 사슬로 관리하면?
- 멤버 카드가 준비율과 가방 여유를 둘 다 보여야 하나?
- 공개/비공개를 종류 단위 기본값으로 둘 수 있나?
- 잘못된 가방의 짐은 체크 자체를 막아야 하지 않나?

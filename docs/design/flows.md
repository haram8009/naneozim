# 12/18 흐름

12/18에 쓰는 화면을 사용자가 지나가는 경로로 묶었다. 한 줄이 한 경로이고, 화살표 뒤 괄호 안은 누르는 곳, 줄 끝 괄호는 그 경로가 맡는 [스토리](../product/stories.md)다. 경로마다 `[확정]` 화면이 있어야 구현할 수 있다. **⚠는 `[확정]` 화면이 아직 없는 단계**이고, [결정 대기](../decisions/open.md)의 '화면'에서 정한다.

- Figma: `Screens · 작업 중` 맨 위 섹션 [12/18 흐름](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1055-13094). 상자의 화면 이름을 누르면 그 프레임으로 간다. 빨간 테두리가 빈 단계다.
- 화면을 확정하거나 새로 만들면 이 문서와 Figma 섹션을 같이 고친다. 상태의 원본은 프레임 이름 앞의 접두어다.

## 참여 · 방장

- [여행방 만들기 · 기본](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=662-8581) `[확정]` → (만들기) [여행방 홈 · 방장 혼자](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1055-11295) `[확정]` → (초대) 카카오톡 공유 `[시스템 화면]` (S1 · S2)

## 다시 들어오기

- 사이트 주소 열기(로그인, 참여한 방 있음) `[시스템]` → [여행방 홈](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=982-10928) `[확정]` · 방이 없으면 [여행방 만들기 · 처음 진입](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=660-8557) `[확정]` (S3)

## 참여 · 동행자

- [초대 미리보기](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=66-645) `[확정]` → (여행 참여) [이름 입력 · 처음](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1068-12426) `[확정]` → (참여 완료) [여행방 홈](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=982-10928) `[확정]` (S3)
- [초대 미리보기 · 인원 마감](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=67-682) `[확정]` (S3)
- [초대 미리보기 · 열 수 없는 링크](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1078-12440) `[확정]` → (메인 화면으로 가기) [여행방 만들기 · 처음 진입](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=660-8557) `[확정]` (S2)
- [이름 입력 · 처음](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1068-12426) `[확정]` → (이미 있는 이름) [이름 입력 · 중복 오류](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=55-830) `[확정]` (S3)

## 공용 짐 (홈에서)

- [여행방 홈](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=982-10928) `[확정]` → (+ 추가) [공용 짐 추가](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1094-18884) `[확정]` (S5)
- [여행방 홈](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=982-10928) `[확정]` → (점선 + · 담당자 아바타) [담당자 선택 · 아직 미정 고름](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1055-11868) `[확정]` → (아직 미정 고르고 확인) [담당 비우기 확인](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1055-11998) `[확정]` (S6)
- [여행방 홈](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=982-10928) `[확정]` → (줄 누름) [공용 짐 수정](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1096-12577) `[확정]` → (공용 짐 삭제) [공용 짐 삭제 확인](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1099-12736) `[확정]` (S5 · S6)
- [공용 짐 수정](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1096-12577) `[확정]` → (샀어요, 금액 입력하기) [구매 금액 입력](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1100-12863) `[확정]` (S21)
- [여행방 홈](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=982-10928) `[확정]` → (챙긴 짐) [여행방 홈 · 챙긴 짐 펼침](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1020-11170) `[확정]` (S6)
- [여행방 홈](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=982-10928) `[확정]` → (멤버 카드) [다른 멤버의 짐](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=456-5095) `[확정]` (S8 · S17)

## 내 짐

- [내 짐 · 종류별·가방별](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=955-9598) `[확정]` → (+ 추가) [내 짐 추가](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1101-12992) `[확정]` (S5 · S10)
- [내 짐 · 종류별·가방별](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=955-9598) `[확정]` → (줄 누름) [내 짐 수정 · 개인](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1094-13841) `[확정]` → (짐 삭제) [개인 짐 삭제 확인](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1094-17420) `[확정]` (S5 · S17)
- [내 짐 · 종류별·가방별](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=955-9598) `[확정]` → (필수 짐 줄 누름) [내 짐 수정 · 필수](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1094-13905) `[확정]` → (짐 삭제) [필수 짐 삭제 확인](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1094-13639) `[확정]` (S5)
- [내 짐 · 종류별·가방별](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=955-9598) `[확정]` → (허용량 수정 ›) [수하물 허용량 · 직접 입력](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1094-18967) `[확정]` (S18)
- [내 짐 · 가방별](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1017-11061) `[확정]` → (꾹 눌러 끌기) [내 짐 · 가방별 · 끄는 중](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1106-14136) `[확정]` (S19 · S10)
- [내 짐 · 종류별](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=955-9598) `[확정]` → (꾹 눌러 끌기) [내 짐 · 종류별 · 끄는 중](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1094-19087) `[확정]` (S19 · S10)
- [내 짐 · 허용량 없음](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1105-13110) `[확정]` → (허용량 넣기) [수하물 허용량 · 직접 입력](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1094-18967) `[확정]` (S18 · S19)
- [내 짐 · 종류별·가방별](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=955-9598) `[확정]` → (목록 확정 (확인할 짐 있을 때)) [확인할 짐 시트](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1094-17229) `[확정]` → (그대로 확정) [내 짐 · 확정 후](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1055-12745) `[확정]` (S19 · S10)

## 경비

- [경비 · 정산 접힘](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1083-16521) `[확정]` → (정산 자세히 보기) [경비 · 정산 펼침](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1083-16666) `[확정]` (S13)
- [경비 · 정산 접힘](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1083-16521) `[확정]` → (+ 지출) [지출 추가 · 남는 원 있음](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1094-18280) `[확정]` (S11)
- [경비 · 정산 접힘](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1083-16521) `[확정]` → (지출 줄) [지출 상세](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1094-17857) `[확정]` → (고침) [지출 상세 · 고치는 중](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1094-17686) `[확정]` (S12)
- [지출 상세](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1094-17857) `[확정]` → (지출 삭제) [지출 삭제 확인](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=366-2719) `[확정]` (S12)
- [경비 · 지출 없음](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=504-7737) `[확정]` → (첫 지출 추가) [지출 추가 · 입력 전](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1094-18509) `[확정]` (S11 · S13)
- 구매 지출의 [지출 상세](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1094-17857) `[확정]` → (지출 삭제) [지출 삭제 확인 · 구매 지출](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1094-18837) `[확정]` (S12 · S21)

# 12/18 흐름

12/18에 쓰는 화면을 사용자가 지나가는 경로로 묶었다. 한 줄이 한 경로이고, 화살표 뒤 괄호 안은 누르는 곳, 줄 끝 괄호는 그 경로가 맡는 [스토리](../product/stories.md)다. 경로마다 `[확정]` 화면이 있어야 구현할 수 있다. **⚠는 `[확정]` 화면이 아직 없는 단계**이고, [결정 대기](../decisions/open.md)의 '화면'에서 정한다.

- Figma: `Screens · 작업 중` 맨 위 섹션 [12/18 흐름](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1055-13094). 상자의 화면 이름을 누르면 그 프레임으로 간다. 빨간 테두리가 빈 단계다.
- 화면을 확정하거나 새로 만들면 이 문서와 Figma 섹션을 같이 고친다. 상태의 원본은 프레임 이름 앞의 접두어다.

## 참여 · 방장

- 여행방 만들기의 날짜 선택과 오류는 [날짜 선택 화면과 부분 상태](figma-map.md#날짜-선택-화면과-부분-상태)를 따른다.
- [여행방 만들기 · 기본](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-5542) `[확정]` → (만들기) [여행방 홈 · 방장 혼자](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-6615) `[확정]` → (초대) 카카오톡 공유 `[시스템 화면]` (S1 · S2)

## 다시 들어오기

사이트 주소를 연 뒤 보낼 곳을 고르는 동안은 가운데에 브랜드 마크와 '나너짐'이 보인다.

- 사이트 주소 열기(로그인, 참여한 방 있음) `[시스템]` → [여행방 홈](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1127-6040) `[확정]` · 방이 없으면 [여행방 만들기 · 처음 진입](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-5481) `[확정]` (S3)
- 사이트 주소 열기(로그인 안 함) `[시스템]` → [첫 방문 소개](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1407-7614) `[확정]` → (여행방 만들기) [여행방 만들기 · 처음 진입](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-5481) `[확정]` → (값 입력 후 만들기) 카카오 로그인 `[시스템 화면]` → (로그인 성공) 여행방 만들기 · 기본(넣은 값 그대로) → (만들기 다시 누름) 여행방 홈 · 방장 혼자 (S1 · S3)
- 사이트 주소 열기(내 정보를 못 불러옴) `[시스템]` → [접속 오류](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1397-8081) `[확정]` → (다시 시도) 사이트 주소 열기 (S3) · (의견 보내기) [의견 보내기](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1414-31421) `[확정]`
- 첫 방문 소개 → (홈 화면에 추가하기) 설치 방법 → (소개로 돌아가기) 첫 방문 소개. 카카오톡에서는 외부 브라우저 안내에서 사이트 주소를 복사한다 (#790)
- 홈 화면 아이콘으로 열기(로그인 안 함) `[시스템]` → 첫 방문 소개 → (로그인) 카카오 로그인 `[시스템 화면]` → 마지막으로 연 여행방 홈. [로그인]은 홈 화면에서 열었을 때만 보인다 (#348)
- 비로그인 첫 방문 소개·여행방 만들기 입력·참여 가능한 초대 미리보기 → 로그인이 잘 안 되시나요? → 로그인 도움말 [확정] → 닫기 → 원래 화면과 입력 유지 (#691)
- 카카오 로그인을 취소하면 입력이 채워진 여행방 만들기 화면으로 돌아온다 (S3)

## 참여 · 동행자

- [초대 미리보기](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1407-7662) `[확정]` → (여행 참여) [이름 입력 · 처음](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-5444) `[확정]` → (참여 완료) [여행방 홈](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1127-6040) `[확정]` (S3)
- [초대 미리보기 · 인원 마감](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1397-7935) `[확정]` (S3)
- [초대 미리보기 · 열 수 없는 링크](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1408-7590) `[확정]` → (메인 화면으로 가기) [여행방 만들기 · 처음 진입](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-5481) `[확정]` (S2)
- [이름 입력 · 처음](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-5444) `[확정]` → (이미 있는 이름) [이름 입력 · 중복 오류](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-6435) `[확정]` (S3)

## 여행방 안 공통

- 여행방 홈·내 짐을 처음 불러오는 동안은 내용 자리가 비어 있고 아래 탭만 보인다.
- 여행방 홈·내 짐·경비를 처음 불러오다 연결이 끊기면 [오프라인 복귀](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1471-58269) `[확정]` → (다시 시도) 같은 화면 (#348)
- 연결이 끊긴 채 아직 열어 보지 않은 아래 탭(내 정보 포함)을 누르면 같은 안내 → (다시 시도) 누른 탭, (뒤로) 보던 화면. 아래 탭이 없는 화면을 누르면 보던 화면에 남고 토스트 '잠시 후 다시 시도해 주세요.' (#730)
- 여행방을 만들거나 참여한 직후 홈을 열지 못하면 같은 안내 → (뒤로) 만들기·이름 입력 화면 → (버튼 다시 누름) 이미 만든·참여한 방 (#744)
- 여행방 만들기의 응답을 받지 못하면 짐 고르기 화면에 남아 오류 토스트 → (버튼 다시 누름) 이미 만들어졌으면 그 방, 아니면 새로 만든 방 (#758)
- 멤버가 아닌 여행방 주소를 열거나 보던 중 내보내지면 토스트 '여행방을 찾을 수 없어요.'와 함께 내 여행(`/trips`)으로 간다. 방을 나간 사람도 내 여행으로 간다. 나가기의 응답 전에 다른 방이나 방 밖의 화면으로 떠났으면 토스트만 띄우고 옮기지 않는다(#784). 담당자 정하기, 체크, 목록 확정, 초대처럼 다른 요청의 응답 전에 떠났을 때도 같다(#797, #800). 내 여행에서 연 만들기 화면은 뒤로를 누르면 내 여행으로 돌아온다.
- 없는 주소를 열면 토스트 '열 수 없는 주소예요.'와 함께 사이트 입구로 간다.
- 짐 추가의 응답 전에 떠났으면 지금 화면을 옮기지 않는다. 실패하면 보낸 이름으로 토스트 `'전기포트'를 추가하지 못했어요. 다시 추가해 주세요.`를, 추가됐는지 모르면 `'전기포트' 추가 결과를 확인하지 못했어요. 짐 목록을 확인해 주세요.`를 띄운다 (#784)
- 짐 수정·삭제 중 그 짐이 이미 지워졌으면 토스트 '짐을 찾을 수 없어요.'와 함께 연 목록으로 돌아간다.

## 공용 짐 (홈에서)

- [여행방 홈](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1127-6040) `[확정]` → (+ 추가) [공용 짐 추가](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1114-14377) `[확정]` (S5)
- [여행방 홈 · 공용 짐 없음](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1639-9395) `[확정]` → (첫 공용 짐 추가) [공용 짐 추가](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1114-14377) `[확정]` (S5)
- [여행방 홈](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1127-6040) `[확정]` → (점선 + · 담당자 아바타) [담당자 선택 · 아직 미정 고름](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1127-6500) `[확정]` → (아직 미정 고르고 확인) [담당 비우기 확인](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1127-6823) `[확정]` (S6)
- [여행방 홈](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1127-6040) `[확정]` → (줄 누름) [공용 짐 수정](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-7344) `[확정]` → (공용 짐 삭제) [공용 짐 삭제 확인](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-7605) `[확정]` (S5 · S6)
- [공용 짐 수정](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-7344) `[확정]` → (샀어요, 금액 입력하기) [구매 금액 입력](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-9483) `[확정]` (S21)
- [여행방 홈](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1127-6040) `[확정]` → (챙긴 짐) [여행방 홈 · 챙긴 짐 펼침](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1127-6334) `[확정]` (S6)
- [여행방 홈](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1127-6040) `[확정]` → (멤버 카드) [다른 멤버의 짐](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-9241) `[확정]` (S8 · S17)

## 내 짐

- [내 짐 · 종류별·가방별](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1127-4922) `[확정]` → (+ 추가) [내 짐 추가](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-9111) `[확정]` (S5 · S10)
- [내 짐 · 짐 없음](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1639-9723) `[확정]` → (첫 짐 추가) [내 짐 추가](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-9111) `[확정]` (S5)
- [내 짐 · 종류별·가방별](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1127-4922) `[확정]` → (줄 누름) [내 짐 수정 · 개인](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1386-7143) `[확정]` → (짐 삭제) [개인 짐 삭제 확인](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-8561) `[확정]` (S5 · S17)
- [내 짐 · 종류별·가방별](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1127-4922) `[확정]` → (필수 짐 줄 누름) [내 짐 수정 · 필수](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1386-7218) `[확정]` → (짐 삭제) [필수 짐 삭제 확인](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-9019) `[확정]` (S5)
- [내 짐 · 종류별·가방별](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1127-4922) `[확정]` → (공용 짐 줄 누름) [공용 짐 수정](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-7344) `[확정]` → 저장·삭제·뒤로는 내 짐으로 (S5)
- [내 짐 · 종류별·가방별](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1127-4922) `[확정]` → (허용량 수정 ›) [수하물 허용량 · 직접 입력](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-7825) `[확정]` (S18)
- [내 짐 · 가방별](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1127-5098) `[확정]` → (꾹 눌러 끌기) [내 짐 · 가방별 · 끄는 중](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1127-5648) `[확정]` (S19 · S10)
- [내 짐 · 종류별](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1127-4922) `[확정]` → (꾹 눌러 끌기) [내 짐 · 종류별 · 끄는 중](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1127-5845) `[확정]` (S19 · S10)
- [내 짐 · 허용량 없음](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-8361) `[확정]` → (허용량 넣기) [수하물 허용량 · 직접 입력](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-7825) `[확정]` (S18 · S19)
- [내 짐 · 종류별·가방별](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1127-4922) `[확정]` → (목록 확정 (확인할 짐 있을 때)) [확인할 짐 시트](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1127-5452) `[확정]` → (그대로 확정) [내 짐 · 확정 후](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1127-5276) `[확정]` (S19 · S10)

## 경비

- [경비 · 정산 접힘](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-9361) `[확정]` → (정산 자세히 보기) [경비 · 정산 펼침](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1114-15433) `[확정]` (S13)
- [경비 · 정산 접힘](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-9361) `[확정]` → (+ 지출) [지출 추가 · 남는 원 있음](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1114-15739) `[확정]` (S11)
- [경비 · 정산 접힘](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-9361) `[확정]` → (지출 줄) [지출 상세](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-9880) `[확정]` → (고침) [지출 상세 · 고치는 중](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-9802) `[확정]` (S12)
- [지출 상세](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-9880) `[확정]` → (지출 삭제) [지출 삭제 확인](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-9781) `[확정]` (S12)
- [경비 · 지출 없음](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-9316) `[확정]` → (첫 지출 추가) [지출 추가 · 입력 전](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-9707) `[확정]` (S11 · S13)
- 구매 지출의 [지출 상세](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-9880) `[확정]` → (지출 삭제) [지출 삭제 확인 · 구매 지출](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1122-10091) `[확정]` (S12 · S21)

## S20 공용 짐 자동 분배 [확정]

홈 → 자동 분배하기 → [진입 조건·계산·미리보기](figma-map.md#자동-분배) → 이대로 나누기 → [적용 중·본인 결과 31~36](figma-map.md#열린-이슈-보완-화면--확정). 새 차단과 주의는 내 짐에서 정리한다. 충돌·만료는 이전 안을 버리고 직접 다시 계산한다. 시간 초과와 참고용 대안은 직접 정하거나 다시 계산한다.

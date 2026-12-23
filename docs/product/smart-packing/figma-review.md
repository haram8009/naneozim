# 3-C 화면 대조 · 정책 확정

2026-12-23 추가 자료로 [확정 화면 74개와 제품 정책의 차이](figma-screens.md)를 정리했다. 아래 대조와 보완 목록은 이전 기준 커밋 당시의 기록이다. 신규 화면 74개에 [확정]을 표시했다.

[나너짐 UXUI](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI) 작업 페이지와 [프레임 매핑](https://github.com/haram8009/naneozim/blob/867e93e/docs/design/figma-map.md) 기준. 상태는 매핑 문서 기준이다. 제품 정책은 [3-C 결정](README.md)을 따른다. 피그마 원본 상태는 변경하지 않았다.

| 화면 | 상태와 확인 경로 | 신규 정책과의 접점 |
|---|---|---|
| [이름 확인](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1314-7638) · [후보 선택](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1314-7845) | 확정, 캔버스와 매핑 | 3-A 자동 분석 후 후보 선택만 사용자 요청으로 열기. 이름 변경은 선택 사항. 개당 무게는 g로 변경 |
| [수치 포함 이름](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1314-7980) | 확정, 매핑 | 원래 이름과 수치를 보존하고 입력된 수치를 검증 완료로 간주하지 않음 |
| [용량 고르기](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1347-16197) | 대기, 캔버스와 매핑 | 100Wh 경계 중복 제거 필요. 규칙 확인 전 시안 수치·판정 문구를 규칙으로 사용하지 않음. 구간과 직접 입력을 함께 제공 |
| [위치](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1314-8250) · [수량](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1314-8334) | 대기, 매핑 | 명시적으로 선택해야만 변경. 닫으면 원래 값 유지 |
| [확정 전 확인](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1347-9805) · [정리 끝](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1347-9775) | 대기, 매핑 | 개별 열기와 순서대로 처리하기. 필수 조건을 모르는 상태와 직접 확인 가능 상태 구분. 자동 제외 없음. 현지 구매 전환은 후속 범위 |

## 4라운드 · 기존 화면과 원문 대조

- [참여 직후](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1314-5713)와 [내 짐 첫 진입](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1314-7313)은 동일한 초기 선택 시트를 쓴다. 기존 ‘늘 챙기는 짐’은 기본 목록이다. ‘기본 짐’으로 이름을 바꾸고 개인 저장 목록을 최상단에 표시한다.
- [추천 없는 방](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1314-6693)에서 목적지 추천 부재와 개인 저장 목록 부재를 구분한다. 초기 선택 API는 이미 선택을 마친 경우 아무것도 변경하지 않아 재추가 경로가 필요하다.
- [내 여행](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1394-7190)은 지난 여행을 표시한다. [메뉴](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1399-7722)에 독립 관리 항목을 추가한다.

## 5라운드 · 사진 체크 진입 검토

[종류별](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1127-4922)과 [가방별](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1127-5098)은 공통 진입점이 필요하다. [드래그 중](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1127-5845)에는 위치 이동과 충돌하지 않아야 한다. [현재 화면 코드](https://github.com/haram8009/naneozim/blob/867e93e/frontend/src/pages/MyItemsView.vue)는 상단 추가와 하단 목록 확정을 제공한다. 기준 커밋의 프레임 매핑에서 사진 전용 시안은 확인되지 않았다.

## 디자인 보완 목록

| 스토리 | 기존 화면에서 유지 | 추가 설계 및 확인 |
|---|---|---|
| S23·24 | 이름 확인과 후보 시트 | 최초 전송 안내·거절·설정, 자동 조회 중·취소·한도와 무게 g |
| S25·26 | 용량·위치·정리 시트의 구조 | 단위 전환, 액체 및 기타 조건, 미해결 재진입·버전 변경·차단/경고 병기 |
| S27~29 | 초기 선택과 메뉴·지난 여행 | 저장 목록 관리·제외 해제·비어 있음, 단일 안내·복수 및 종료 제안, 6개와 전체보기 |
| S30·31 | 내 짐 상단·하단과 드래그 | 촬영·선택·미리보기·실패·권한 거절·복귀, 결과 행 편집·삭제·보류, 위치 설정·확정 해제 예고, 부분 성공 및 추천 |

각 화면은 360px 폭과 키보드 열림, 시트 닫기 후 포커스, 긴 이름과 요청 중 중복 탭을 검수한다. 표의 신규 화면은 설계 대상이며 피그마 원본을 변경하지 않았다.

# 스마트 짐 관리 확정 화면 v1.1

Screens · 작업 중 · 스마트 짐 관리 74개 프레임 · [확정]

[내 정보·베타·짐 관리·자동 분배 보완 화면 36개](../../design/figma-map.md#열린-이슈-보완-화면--확정)도 확정했다. 두 묶음은 총 110개다. 메뉴 진입은 기존 P1 · 17보다 보완 화면 01~04를 우선한다.

[제품 정책](README.md) · [상세 명세](spec.md) · [인수 기준](acceptance-map.md)

## 확정 화면과 제품 기준의 차이

- 초기 목록은 기본 짐 → 여행지 추천 짐 → 자주 챙기는 짐 순이다. PRD는 개인 저장 목록을 최상단에 둔다.
- 카메라는 우측 하단 플로팅 버튼을 유지했다. PRD는 상단 추가 옆에 둔다.
- ON_PERSON은 ‘몸에 지님’으로 표시한다. 기존 문서의 ‘들고 타기’와 같은 위치다.
- 반입 수치와 한도는 화면 예시다. 규정 상세에는 공식 자료 및 확인 기준일 자리를 두며, 검증 전에는 미확인으로 남긴다.

## 피그마 화면 찾아보기

총 74개 화면을 기능별로 정리했다. 각 화면명을 누르면 해당 피그마 프레임이 열린다.

[내 짐 첫 진입 변형 2개](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/?node-id=1453-17499) · [선택과 개별 편집 상세 상태 6개](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/?node-id=1465-42336) · [저장한 짐 관리](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/?node-id=1453-9617)

### [사진으로 짐 확인](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/?node-id=1453-10202) · 18개

| 화면 ID | 피그마 화면명 |
| --- | --- |
| [확정] F01 · 01 | [내 짐 · 카메라](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9948) |
| [확정] F01 · 02 | [사진 선택](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10002) |
| [확정] F01 · 03 | [사진 미리보기](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10074) |
| [확정] F01 · 04 | [사진 분석 중](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10116) |
| [확정] F01 · 05 | [매칭과 수량 확인 필요](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10151) |
| [확정] F01 · 06 | [인식 결과 검토](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10202) |
| [확정] F01 · 07 | [인식 수정과 매칭](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10251) |
| [확정] F01 · 08 | [미인식 물품 추가](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10341) |
| [확정] F01 · 09 | [등록 수량 초과](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10417) |
| [확정] F01 · 10 | [보관 위치 일괄 선택](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1461-32305) |
| [확정] F01 · 11 | [부분 성공 · 보류](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10518) |
| [확정] F01 · 12 | [확인 완료](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10564) |
| [확정] F01 · 13 | [준비 현황 반영](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10603) |
| [확정] F01 · 14 | [카메라 권한 거부](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10665) |
| [확정] F01 · 15 | [사진 형식 오류](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10737) |
| [확정] F01 · 16 | [인식 실패](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10804) |
| [확정] F01 · 17 | [분석 오류](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10859) |
| [확정] F01 · 18 | [보류 건만 재검증](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10914) |

### [자주 챙기는 짐](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/?node-id=1453-10986) · 20개

| 화면 ID | 피그마 화면명 |
| --- | --- |
| [확정] F02 · 01 | [반복 등록 추천](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9205) |
| [확정] F02 · 02 | [여러 물품 추천](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9280) |
| [확정] F02 · 03 | [종료 여행 첫 방문](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9371) |
| [확정] F02 · 04 | [짐 고르기](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9424) |
| [확정] F02 · 04a | [기본 짐 펼침](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-17336) |
| [확정] F02 · 04b | [여행지 추천 짐 펼침](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-17416) |
| [확정] F02 · 05 | [전체 추가 · 재검증](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9478) |
| [확정] F02 · 05a | [전체 해제](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1465-42337) |
| [확정] F02 · 05b | [일부 선택](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1465-42449) |
| [확정] F02 · 05c | [이번 여행 정보 수정](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1465-42564) |
| [확정] F02 · 05d | [이번 여행 목록에서 빼기](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1465-42728) |
| [확정] F02 · 06 | [일괄 등록 결과](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9535) |
| [확정] F02 · 07 | [마이페이지 관리](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9617) |
| [확정] F02 · 07a | [긴 이름과 스크롤](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1465-42867) |
| [확정] F02 · 08 | [직접 저장](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9669) |
| [확정] F02 · 08a | [직접 등록 · 키보드](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1465-43044) |
| [확정] F02 · 09 | [기본 정보 수정](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9751) |
| [확정] F02 · 10 | [저장 목록 삭제](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9834) |
| [확정] F02 · 11 | [추천 제외 해제](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1461-36200) |
| [확정] F02 · 12 | [저장 전 빈 목록](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9927) |

### [물품 등록과 반입 검증](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/?node-id=1453-10987) · 18개

| 화면 ID | 피그마 화면명 |
| --- | --- |
| [확정] F03 · 01 | [물품명 입력](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8118) |
| [확정] F03 · 02 | [분석 중](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8161) |
| [확정] F03 · 03 | [추가 조건 필요](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8071) |
| [확정] F03 · 04 | [배터리 정보](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8204) |
| [확정] F03 · 05 | [검증 완료 · 무게 수정](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8293) |
| [확정] F03 · 06 | [분석 실패 · 재시도](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8340) |
| [확정] F03 · 07 | [액체류](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8386) |
| [확정] F03 · 08 | [스프레이](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8459) · 앱은 액체류 시트에서 함께 받음 |
| [확정] F03 · 09 | [날붙이](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-25795) |
| [확정] F03 · 10 | [인화성 물품](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8609) · 앱에서는 만들지 않음(S25) |
| [확정] F03 · 11 | [의약품](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8682) · 앱에서는 만들지 않음(S25) |
| [확정] F03 · 12 | [주류 · 복수 조건](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8755) · 앱은 여러 단계 이동만 따름 |
| [확정] F03 · 13 | [상세 식별](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8832) |
| [확정] F03 · 14 | [반입 금지](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1471-49601) |
| [확정] F03 · 15 | [위치 변경](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8971) |
| [확정] F03 · 16 | [합산 수량 초과](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9042) |
| [확정] F03 · 17 | [무게 직접 입력](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9102) |
| [확정] F03 · 18 | [등록 직전 재검증](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9145) |

### [추가 화면](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1471-53677) · 18개

| 화면 ID | 피그마 화면명 |
| --- | --- |
| [확정] P0 · 01 | [물품명 전송 안내](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1471-53678) |
| [확정] P0 · 02 | [사진 전송 안내](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1471-53777) |
| [확정] P0 · 03 | [AI 전송 설정](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1471-53897) |
| [확정] P0 · 04 | [물품 분석 한도](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1471-53931) |
| [확정] P0 · 05 | [사진 확인 한도](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1471-54024) |
| [확정] P0 · 06 | [미확인 저장 완료](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1471-54133) |
| [확정] P0 · 07 | [목록 확정 해제 예고](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1471-54165) |
| [확정] P1 · 08 | [복수 물품 매칭](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1471-54278) |
| [확정] P1 · 09 | [용량 구간 및 모름](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1471-54410) · 앱에서는 만들지 않음(S25) |
| [확정] P1 · 10 | [미해결 항목 정리](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1471-54529) |
| [확정] P1 · 11 | [무게 미입력 현황](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1471-54568) |
| [확정] P1 · 12 | [반입 규정 상세](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1471-54605) |
| [확정] P1 · 13 | [자주 챙기는 짐 전체보기](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1471-54643) |
| [확정] P1 · 14 | [이전 정보 재사용](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1471-54723) |
| [확정] P1 · 15 | [여러 물품 추천 안내](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1471-54875) |
| [확정] P1 · 16 | [단일 물품 추천 안내](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1471-54957) |
| [확정] P1 · 17 | [메뉴 진입](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1471-55039) |
| [확정] P2 · 18 | [다른 사진 확인](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1471-55080) |

## 사진으로 짐 확인

- 카메라에서 촬영하거나 앨범에서 사진 한 장을 고른다. 사진 첫 전송 전에 목적과 범위를 안내하고 거절 경로를 제공한다. 한도에 도달하면 직접 체크한다.
- 이름 옆 개수는 사진에서 찾은 수량이다. 연필은 인식 정보 수정, 휴지통은 이번 결과에서 제거다. 체크박스와 전체 선택은 없다.
- 등록 3개, 인식 4개인 경우 ‘3개 모두 체크’ 또는 ‘건너뛰기’를 선택한다. 기존 등록 수량은 바뀌지 않는다. 후보가 여러 개면 직접 복수 연결하거나 새로 등록한다.
- 미확인 행만 제외하고 나머지를 적용한다. 적용 가능 행이 없으면 진행하지 않는다. 새 짐이 포함되면 확정 해제를 미리 알리고 실제 등록 성공 시에만 해제한다.
- 결과에서 기존 체크·신규 등록·이미 챙긴 짐·보류를 구분한다. 보류 건만 재확인하고 추천 저장, 다른 사진 확인 또는 완료를 선택한다.

## 자주 챙기는 짐

- 첫 진입은 기본 7/7, 추천 0/7, 자주 챙기는 짐 6/6으로 13종을 담는 예시다. 펼침 토글 아래 전체 선택·해제를 두고 해당 목록만 갱신한다. 전체보기에서 다른 후보를 선택하거나 목록 관리로 이동한다.
- 앱의 영역 순서는 PRD 4장을 따르고, 6개를 넘는 목록의 선택 범위는 [12/23 처음 짐 고르기의 선택 범위](../../decisions/log.md#2026-12-23)를 따른다.
- 등록된 품목은 기본 미선택이다. 직접 선택하면 독립 항목으로 추가한다. 선택 수가 0이면 추가할 수 없다. 추가 후 미해결 항목은 개별 또는 순서대로 확인한다.
- 여행별 수정·빼기는 저장한 기본값을 바꾸지 않는다. 이전 조건은 사용자가 재사용에 동의한 뒤 현재 여행 기준으로 검증한다.
- 하단 내 정보 탭에서 자주 챙기는 짐으로 진입한다. 제목 옆 ＋로 직접 저장하고 행의 연필로 이름·수량·개당 무게·기본 위치·추가 정보를 수정한다. 긴 목록은 세로로 스크롤하고 키보드 위에서 저장한다.
- 저장 탭의 휴지통은 삭제 확인 뒤 자동 추천을 중지하고 여행 기록을 유지한다. 추천 제외 탭의 휴지통은 제외 설정만 해제한다.
- 단일 추천은 바로 저장, 복수 추천은 확인하기로 시트를 연다. 여행 종료 제안은 별도 화면이다.

## 등록과 목록 확정

- 물품명과 사진은 첫 전송 안내 및 설정을 분리한다. 분석 중 취소하거나 한도 초과 시 직접 입력한다. 분석 실패 시 재시도 또는 미확인 저장이 가능하다.
- 개별 무게와 항목 합계는 g, 가방 합계는 kg으로 표시한다. 미입력 건수를 표시하고 개별 입력으로 연결한다.
- 위치 미정·무게 미입력·추가 조건 누락은 저장 가능하다. 전면 금지는 등록을 막는다. 잘못된 위치·수량 초과 등 차단 사유는 목록 확정 전에 해소해야 한다.
- 배터리 정보는 mAh와 전압 또는 Wh로 입력한다. ‘잘 모르겠어요’는 미해결로 남기고 확정 전 확인에서 다시 연다.
- 규정 상세에서 노선·검사 범위·필요 정보·출처·확인 기준일을 확인한다. 미확인 저장을 반입 허용으로 표시하지 않는다.

# 스마트 짐 관리 화면 시안 v1.1

2026-12-23 · Screens · 작업 중 · 56개 프레임 모두 상태 접두어 없음

신규 기능 명세서 v1.1에서 변경된 화면과 동작을 정리했다. 아래 예시와 점검 항목은 피그마 시안을 설명한다. 구현과 인수 테스트는 [제품 정책](README.md), [상세 명세](spec.md), [인수 기준](acceptance-map.md)을 따른다.

## 구현 전에 구분할 사항

| 항목 | 시안 | 확정 제품 정책 |
| --- | --- | --- |
| 사진 수량 | 일부 준비와 등록 수량 변경을 예시로 보여 준다. | 수량이 다르면 확인을 요청한다. 직접 확인 후 전체 체크하며 등록 수량은 보존한다. |
| 여러 후보 | 매칭 대상을 바꾸는 화면이 있다. | 후보가 여럿이면 자동 선택하지 않고 복수 선택과 새 항목 등록을 지원한다. |
| 초기 목록 | 기본 짐, 여행지 추천 짐, 자주 챙기는 짐 순서로 표시한다. | 개인 저장 목록을 최상단에 둔다. |
| 이미 등록한 품목 | 등록됨으로 표시하고 선택에서 제외한다. | 기본 선택에서 제외하되 직접 선택하면 독립 항목으로 추가한다. |
| 위치·무게 | 위치 선택과 kg 단위 입력 예시를 사용한다. | 위치 미정을 허용한다. 개당 무게는 g 기준이다. |
| 분석 장애 | 재시도와 등록 제한 상태를 보여 준다. | 직접 입력해 미확인으로 저장할 수 있다. 반입 허용으로 처리하지 않는다. |

## 피그마 화면 찾아보기

총 56개 화면을 기능별로 정리했다. 각 화면명을 누르면 해당 피그마 프레임이 열린다.

[내 짐 첫 진입 변형 2개](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/?node-id=1453-17499) · [선택과 개별 편집 상세 상태 6개](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/?node-id=1465-42336) · [저장한 짐 관리](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/?node-id=1453-9617)

### [사진으로 짐 확인](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/?node-id=1453-10202) · 18개

| 화면 ID | 피그마 화면명 |
| --- | --- |
| F01 · 01 | [내 짐 · 카메라](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9948) |
| F01 · 02 | [사진 선택](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10002) |
| F01 · 03 | [사진 미리보기](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10074) |
| F01 · 04 | [사진 분석 중](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10116) |
| F01 · 05 | [매칭과 수량 확인 필요](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10151) |
| F01 · 06 | [인식 결과 검토](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10202) |
| F01 · 07 | [인식 수정과 매칭](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10251) |
| F01 · 08 | [미인식 물품 추가](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10341) |
| F01 · 09 | [등록 수량 초과](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10417) |
| F01 · 10 | [보관 위치 일괄 선택](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1461-32305) |
| F01 · 11 | [부분 성공 · 보류](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10518) |
| F01 · 12 | [확인 완료](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10564) |
| F01 · 13 | [준비 현황 반영](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10603) |
| F01 · 14 | [카메라 권한 거부](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10665) |
| F01 · 15 | [사진 형식 오류](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10737) |
| F01 · 16 | [인식 실패](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10804) |
| F01 · 17 | [분석 오류](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10859) |
| F01 · 18 | [보류 건만 재검증](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-10914) |

### [자주 챙기는 짐](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/?node-id=1453-10986) · 20개

| 화면 ID | 피그마 화면명 |
| --- | --- |
| F02 · 01 | [반복 등록 추천](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9205) |
| F02 · 02 | [여러 물품 추천](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9280) |
| F02 · 03 | [종료 여행 첫 방문](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9371) |
| F02 · 04 | [짐 고르기](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9424) |
| F02 · 04a | [기본 짐 펼침](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-17336) |
| F02 · 04b | [여행지 추천 짐 펼침](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-17416) |
| F02 · 05 | [전체 추가 · 재검증](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9478) |
| F02 · 05a | [전체 해제](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1465-42337) |
| F02 · 05b | [일부 선택](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1465-42449) |
| F02 · 05c | [이번 여행 정보 수정](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1465-42564) |
| F02 · 05d | [이번 여행 목록에서 빼기](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1465-42728) |
| F02 · 06 | [일괄 등록 결과](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9535) |
| F02 · 07 | [마이페이지 관리](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9617) |
| F02 · 07a | [긴 이름과 스크롤](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1465-42867) |
| F02 · 08 | [직접 저장](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9669) |
| F02 · 08a | [직접 등록 · 키보드](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1465-43044) |
| F02 · 09 | [기본 정보 수정](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9751) |
| F02 · 10 | [저장 목록 삭제](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9834) |
| F02 · 11 | [추천 제외 해제](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1461-36200) |
| F02 · 12 | [저장 전 빈 목록](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9927) |

### [물품 등록과 반입 검증](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/?node-id=1453-10987) · 18개

| 화면 ID | 피그마 화면명 |
| --- | --- |
| F03 · 01 | [물품명 입력](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8118) |
| F03 · 02 | [분석 중](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8161) |
| F03 · 03 | [추가 조건 필요](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8071) |
| F03 · 04 | [배터리 정보](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8204) |
| F03 · 05 | [검증 완료 · 무게 수정](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8293) |
| F03 · 06 | [분석 실패 · 재시도](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8340) |
| F03 · 07 | [액체류](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8386) |
| F03 · 08 | [스프레이](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8459) |
| F03 · 09 | [날붙이](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-25795) |
| F03 · 10 | [인화성 물품](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8609) |
| F03 · 11 | [의약품](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8682) |
| F03 · 12 | [주류 · 복수 조건](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8755) |
| F03 · 13 | [상세 식별](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8832) |
| F03 · 14 | [반입 금지](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8905) |
| F03 · 15 | [위치 변경](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-8971) |
| F03 · 16 | [합산 수량 초과](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9042) |
| F03 · 17 | [무게 직접 입력](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9102) |
| F03 · 18 | [등록 직전 재검증](https://www.figma.com/design/oUN8WSyBuKvFRbbQhU7Y7T/UXUI?node-id=1453-9145) |

## 사진으로 짐 확인 · F01

```text
사진 속 짐 확인

총 4종을 찾았어요                         전체 해제

기존 짐
☑ 보조배터리 1개                            ✎
   기내
☑ 반팔 티셔츠 2개                           ✎
   위탁 · 1/3개 준비

새로 발견한 짐
☑ 칫솔 1개                                  ✎

이미 챙긴 짐
무선 이어폰 1개

＋ 빠진 물품 추가
[ 선택한 짐 3종 확인하기 ]
```

**수량과 수정 동작**

- 이름 옆의 수량은 사진에서 확인한 개수다. 이미 챙긴 짐에는 기존 준비 수량을 표시한다. 하단의 ‘종’은 선택된 물품 종류 수다.
- 반팔 티셔츠가 기존 1/3개 준비 상태이고 사진에서 2개를 확인하면, 확정 결과는 2/3개다. 기존 1개를 더하지 않는다.
- 행 오른쪽 연필은 물품명·매칭 대상·인식 수량을 함께 편집하는 화면(F01 · 07)을 연다. 수량 옆에는 별도 버튼을 두지 않는다.
- 매칭 또는 수량이 불명확하면 ‘정보 입력’을 표시한다. 확인 전에는 선택된 미확정 건수를 하단에 표시한다.

```text
1종을 더 확인해 주세요

준비 완료        보조배터리 1개
일부 준비        반팔 티셔츠 2/3개
새로 등록        칫솔 1개
이미 챙긴 짐     무선 이어폰 1개
추가 확인 필요   선크림                 용량 입력 〉

[ 완료 ]   [ 추가 확인하기 ]
```

- 결과는 상태별로 물품명과 수량을 붙여 표시한다. 일부 준비는 준비 수량/등록 수량으로 표시한다.
- ‘추가 확인하기’는 보류된 물품만 다시 검증한다(F01 · 18). 성공한 물품과 이미 챙긴 짐은 다시 등록하거나 수량을 더하지 않는다.

## 자주 챙기는 짐 · F02

### F-02-06. 내 짐 첫 진입과 짐 고르기

여행방 → 내 짐 첫 진입 → 짐 고르기 시트(F02 · 04, 04a, 04b)

기존 기본 짐과 여행지 추천 짐 아래에 자주 챙기는 짐을 같은 형식으로 표시한다. 저장한 짐이 없으면 앞의 두 목록만 표시한다.

```text
내 짐은 무엇을 챙길까요?

기본 짐                         7/7 선택  ⌄
오키나와 추천 짐                7/7 선택  ⌄
자주 챙기는 짐                  4/6 선택  ⌃
                                  전체 해제
☑ 무선 이어폰 1개
☑ 렌즈 세척액 1개                용량 입력 〉
☑ 삼각대 1개
☑ 카메라 1개
□ 목베개 1개
□ 멀티 어댑터 1개

[ 추천 없이 시작 ]          [ 18종 담기 ]
```

- 각 제목 오른쪽에는 선택 수/대상 수와 펼침 아이콘을 둔다. ‘전체 선택’ 또는 ‘전체 해제’는 펼친 영역의 토글 아래 별도 행에 둔다.
- 전체 동작은 해당 목록에만 적용한다. 접거나 다른 목록을 펼쳐도 선택은 유지한다. 위 예시에서 자주 챙기는 짐만 해제하면 0/6 선택, 하단은 14종 담기로 바뀐다.
- ‘추천 없이 시작’은 추천 물품을 추가하지 않고 내 짐으로 이동한다. ‘담기’에는 선택한 물품 종류 수를 표시한다.

- 자주 챙기는 짐은 첫 화면에서 최대 6종을 제안한다. 저장한 전체 목록은 마이페이지에서 확인한다.

### F-02-07. 자주 챙기는 짐 일괄 등록과 재검증

**이번 여행에 챙길 짐**(F02 · 05)에서 현재 여행에 추가할 물품을 검토한다. 상단 ＋는 자주 챙기는 짐에 직접 저장하는 양식(F02 · 08)을 연다. 저장만으로 여행에 담지 않는다.

| 화면 | 사용자 동작 | 결과 |
| --- | --- | --- |
| F02 · 05 | 전체 선택 | 추가 가능한 5종을 모두 체크한다. ‘5종 선택’, ‘전체 해제’, ‘선택한 5종 반입 조건 확인’을 표시한다. |
| F02 · 05a | 전체 해제 | 0종 선택과 ‘전체 선택’을 표시한다. ‘짐을 선택해 주세요’ 버튼은 비활성화한다. |
| F02 · 05b | 일부 선택 | 3종 선택 시 하단에 ‘선택한 3종 반입 조건 확인’을 표시한다. 체크 해제한 행은 목록에 남는다. |
| F02 · 05c | 행의 연필 선택 | 이번 여행의 물품 정보·수량·보관 위치를 수정한다. ‘적용하기’로 반영하고 취소하면 수정 전 값을 유지한다. |
| F02 · 05d | 행의 휴지통 선택 | ‘이번 여행에서 빼기’를 확인하면 현재 등록 후보에서만 제거한다. 저장한 짐과 이전 여행 기록은 유지한다. |
| F02 · 06 | 반입 조건 확인 | 성공한 항목만 미준비 상태로 등록한다. 보류 항목은 ‘용량 입력’ 또는 ‘위치 변경’으로 이어진다. |

**처리 순서**

1. 저장한 기본값을 가져온다. 이번 여행에 이미 등록한 짐은 ‘등록됨’으로 따로 표시하고 체크·편집·삭제 및 선택 수 집계에서 제외한다.
2. 추가 가능한 각 행에 체크박스, 물품명, 수량·위치, 연필과 휴지통을 둔다. 필요한 행에만 조건 입력 버튼을 표시한다.
3. 선택과 수정 내용을 현재 여행 기준으로 다시 검증한다. 대상이 없으면 확인 버튼을 비활성화한다.
4. 예를 들어 5종 중 3종이 성공하면 ‘3종을 내 짐에 추가했어요’와 남은 2종을 표시한다. 입력을 마친 보류 건만 다시 검증하고 성공한 3종은 중복 등록하지 않는다.

### F-02-08. 자주 챙기는 짐 관리

**진입 경로**

마이페이지 → 자주 챙기는 짐 관리

**화면별 동작**

| 화면 | 표시와 동작 |
| --- | --- |
| F02 · 07 저장한 짐 | ‘저장한 짐’과 ‘추천 제외’ 탭을 둔다. 저장한 짐 제목 오른쪽에 ＋ 하나만 둔다. 별도 편집 모드나 하단 추가 버튼은 제공하지 않는다. |
| F02 · 07a 긴 목록 | 이름 아래 수량·기본 위치·여행 횟수를 표시한다. 이름이 길어도 오른쪽 연필과 휴지통 영역을 유지한다. 화면을 넘는 행은 세로로 스크롤한다. |
| F02 · 08, 08a 직접 저장 | ＋로 이름·기본 수량·기본 보관 위치를 입력한다. 키보드가 열리면 입력창, 취소, 저장하기가 키보드 위에 보이도록 시트를 올린다. |
| F02 · 09 기본 정보 수정 | 행의 연필로 해당 물품의 기본값을 수정한다. 저장하면 다음 여행에 사용할 값이 바뀐다. 기존 여행의 값은 유지한다. |
| F02 · 10 저장 목록 삭제 | 행의 휴지통으로 삭제 확인 시트를 연다. 기존 여행 유지와 자동 추천 중지를 알린다. 취소하면 목록을 그대로 유지한다. |
| F02 · 11 추천 제외 해제 | 휴지통 아이콘을 유지한다. 이 탭에서는 제외 설정만 제거한다. 자동으로 저장하거나 여행에 추가하지 않는다. |
| F02 · 12 빈 목록 | ‘저장한 짐이 없어요’를 표시하고 상단 ＋로 첫 물품을 등록할 수 있게 한다. |

**삭제 정책**

- 자주 챙기는 짐에서 삭제해도 기존 여행방에 등록된 물품은 삭제하지 않는다.
- 기존 물품 등록 이력은 유지한다.
- 삭제한 물품은 자동 추천 제외 대상으로 설정한다.
- 사용자가 직접 재등록할 수 있다.
- 직접 재등록하면 자동 추천 제외 상태를 해제한다.

## 물품 등록과 반입 검증 · F03

```text
물품명
[ 보조배터리                      ]

수량
[ － ]           1개           [ ＋ ]

보관 위치
[ 기내 ✓ ]  [ 위탁 ✕ ]  [ 몸에 지님 ]

개당 예상 무게
[ 200                           ] g

AI 예상 무게예요. 직접 수정할 수 있어요.

총 예상 무게                    200g

⚠️ 배터리 용량 확인이 필요해요.

[ 배터리 정보 입력 ]

[       등록하기 (비활성화)       ]
```

- 반입 불가능 위치를 비활성화하고 제한 사유를 제공한다.
- 기존에 선택한 위치가 반입 불가능한 위치라면 위치 변경을 요청한다.
- 최대 수량이 존재하는 경우 수량 입력 제한을 적용한다.
- 추가 조건이 존재하면 조건별 입력 화면을 제공한다.


- F03 · 04, 07~13은 배터리, 액체류, 스프레이, 날붙이, 인화성 물품, 의약품, 주류 및 상세 식별 조건을 다룬다. 시안 수치와 판정 문구는 예시다.
- F03 · 14~18은 반입 금지, 위치 변경, 합산 수량 초과, 직접 무게 입력 및 등록 직전 재검증 상태를 구분한다.

## 시안 점검 항목

- [ ] 인식 결과에서 물품명 옆 수량과 하단 선택 종류 수가 구분되며 연필로 해당 행의 전체 정보를 수정할 수 있다.
- [ ] 보류 건 재검증 시 성공한 물품의 준비 수량 및 등록 이력이 바뀌지 않는다.
- [ ] 첫 진입에서 기본 짐과 여행지 추천 짐 아래에 저장한 짐이 있을 때만 자주 챙기는 짐이 표시된다.
- [ ] 목록 하나를 전체 해제해도 다른 목록의 선택 수는 유지되고 하단 종류 수가 갱신된다.
- [ ] 전체·일부·0종 선택 상태에서 체크 수와 버튼 문구가 일치하고 0종이면 확인할 수 없다.
- [ ] 여행별 수정·빼기가 저장한 기본값에 영향을 주지 않으며 이미 등록한 짐은 다시 추가되지 않는다.
- [ ] 일괄 등록 중 일부 보류 시 해당 물품만 재검증한다.
- [ ] 긴 이름·긴 목록·키보드 노출 상태에서도 수정·삭제 및 저장 버튼을 사용할 수 있다.
- [ ] 추천 제외 탭의 휴지통은 제외 설정만 해제하고 저장 목록이나 여행 기록을 바꾸지 않는다.

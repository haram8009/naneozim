# GitHub 작업 및 요구사항 추적

[마일스톤 10](https://github.com/haram8009/naneozim/milestone/10) · [명세](../../product/smart-packing/spec.md) · [테스트](../../product/smart-packing/acceptance-map.md) · [계획](README.md)

| 작업 | 상위 또는 검증 | BE | FE |
|---|---|---|---|
| P0 실기기에서 카카오 초대 후 사진 촬영·복귀를 검증한다 | [#434](https://github.com/haram8009/naneozim/issues/434) | — | — |
| S23 텍스트와 사진 전송을 따로 선택하고 한도 초과 시 직접 입력한다 | [#435](https://github.com/haram8009/naneozim/issues/435) | [#436](https://github.com/haram8009/naneozim/issues/436) | [#437](https://github.com/haram8009/naneozim/issues/437) |
| S24 물품명 입력 후 예상 무게와 품목 후보를 자동으로 확인한다 | [#438](https://github.com/haram8009/naneozim/issues/438) | [#439](https://github.com/haram8009/naneozim/issues/439) | [#440](https://github.com/haram8009/naneozim/issues/440) |
| S25 짐별 추가 조건을 입력하고 저장 시 다시 검사한다 | [#441](https://github.com/haram8009/naneozim/issues/441) | [#442](https://github.com/haram8009/naneozim/issues/442) | [#443](https://github.com/haram8009/naneozim/issues/443) |
| S26 목록 확정 전 확인할 짐을 하나씩 정리한다 | [#444](https://github.com/haram8009/naneozim/issues/444) | [#445](https://github.com/haram8009/naneozim/issues/445) | [#446](https://github.com/haram8009/naneozim/issues/446) |
| S27 세 여행에서 직접 등록한 짐을 추천받고 저장한다 | [#447](https://github.com/haram8009/naneozim/issues/447) | [#448](https://github.com/haram8009/naneozim/issues/448) | [#449](https://github.com/haram8009/naneozim/issues/449) |
| S28 개인 저장 목록을 관리하고 여행에 다시 추가한다 | [#450](https://github.com/haram8009/naneozim/issues/450) | [#451](https://github.com/haram8009/naneozim/issues/451) | [#452](https://github.com/haram8009/naneozim/issues/452) |
| S29 지난 여행에서 다음 여행에 가져갈 짐을 저장한다 | [#453](https://github.com/haram8009/naneozim/issues/453) | [#454](https://github.com/haram8009/naneozim/issues/454) | [#455](https://github.com/haram8009/naneozim/issues/455) |
| S30 사진 한 장을 분석해 개인 짐과 인식 결과를 대조한다 | [#456](https://github.com/haram8009/naneozim/issues/456) | [#457](https://github.com/haram8009/naneozim/issues/457) | [#458](https://github.com/haram8009/naneozim/issues/458) |
| S31 검토한 사진 결과로 기존 짐을 체크하고 새 짐을 등록한다 | [#459](https://github.com/haram8009/naneozim/issues/459) | [#460](https://github.com/haram8009/naneozim/issues/460) | [#461](https://github.com/haram8009/naneozim/issues/461) |
| P5 세 기능의 통합 회귀와 운영 중단·복구를 검증한다 | [#462](https://github.com/haram8009/naneozim/issues/462) | — | — |

## 원문 추적

주 연결이 없는 6개 요구사항은 테스트 문서의 별도 추가 사례로 검증한다.

| 요구사항 | 스토리 | 완료 조건과 예외 |
|---|---|---|
| F-01-01 | S30 | AC-1-01 |
| F-01-02 | S23, S30 | AC-1-02, AC-1-03, EX-1-01, EX-1-02, EX-1-03 |
| F-01-03 | S30 | AC-1-04, EX-1-04, EX-1-05 |
| F-01-04 | S30 | AC-1-05, EX-1-07 |
| F-01-05 | S30, S31 | AC-1-06, EX-1-06 |
| F-01-06 | S31 | AC-1-07, AC-1-08, AC-1-09, EX-1-08 |
| F-01-07 | S31 | 추가 사례 F-01-07 |
| F-01-08 | S31 | AC-1-10, AC-1-11, AC-1-12, EX-1-09, EX-1-10, EX-1-11 |
| F-01-09 | S31 | 추가 사례 F-01-09 |
| F-01-10 | S23, S30 | AC-1-13 |
| F-02-01 | S27, S29 | AC-2-01, EX-2-01 |
| F-02-02 | S27 | AC-2-02, AC-2-03, EX-2-03 |
| F-02-03 | S27 | AC-2-04 |
| F-02-04 | S27, S31 | AC-2-05 |
| F-02-05 | S29 | AC-2-06, AC-2-07, EX-2-05 |
| F-02-06 | S28 | AC-2-08, EX-2-04 |
| F-02-07 | S28 | AC-2-09, AC-2-10, EX-2-06, EX-2-07, EX-2-08 |
| F-02-08 | S28, S29 | AC-2-11, AC-2-12, AC-2-13, EX-2-02, EX-2-09 |
| F-03-01 | S24 | EX-3-02 |
| F-03-02 | S23, S24 | AC-3-01, EX-3-01 |
| F-03-03 | S23, S24 | AC-3-04, AC-3-05 |
| F-03-04 | S23, S24 | AC-3-02, AC-3-03, EX-3-03 |
| F-03-05 | S24 | EX-3-04 |
| F-03-06 | S24 | AC-3-06, AC-3-07, AC-3-08, AC-3-09, EX-3-05, EX-3-07 |
| F-03-07 | S25 | AC-3-10, AC-3-11 |
| F-03-08 | S25 | 추가 사례 F-03-08 |
| F-03-09 | S25 | 추가 사례 F-03-09 |
| F-03-10 | S25 | 추가 사례 F-03-10 |
| F-03-11 | S25, S26 | AC-3-13, EX-3-10 |
| F-03-12 | S25, S26 | EX-3-11 |
| F-03-13 | S25, S26 | AC-3-12, EX-3-08 |
| F-03-14 | S25, S26 | 추가 사례 F-03-14 |
| F-03-15 | S25, S26 | AC-3-15, EX-3-09 |
| F-03-16 | S24 | AC-3-14, EX-3-06 |
| F-03-17 | S25, S26 | AC-3-16, AC-3-17, EX-3-12, EX-3-13, EX-3-14 |

## 원문 7장 작업 대조

원래 작업명과 현재 구현 범위를 구분한다. 제외된 작업의 이슈는 대체 동작의 검증 담당이다.

| 원문 행 | 초기 작업 | 확정 범위 | 담당 |
|---|---|---|---|
| 1847 | 표준 물품 DB 설계 | 기존 catalog_item 재사용 | [#439](https://github.com/haram8009/naneozim/issues/439) |
| 1848 | 초기 표준 물품 100~200개 구축 | 기존 104개 기준 중복·누락을 먼저 점검하고 필요한 범위만 보강 | [#439](https://github.com/haram8009/naneozim/issues/439) |
| 1849 | 물품 동의어 데이터 구축 | catalog_alias와 R02 대조 | [#439](https://github.com/haram8009/naneozim/issues/439) |
| 1850 | 물품 카테고리 정의 | 유지 | [#439](https://github.com/haram8009/naneozim/issues/439) |
| 1851 | 물품 조건 코드 정의 | 유지 | [#442](https://github.com/haram8009/naneozim/issues/442) |
| 1852 | 공식 반입 규정 데이터 구축 | 기존 #267 R07 연계. 항공사별 판정 제외 | [#442](https://github.com/haram8009/naneozim/issues/442) |
| 1853 | 물품 분석 AI 프롬프트 및 응답 스키마 정의 | 유지 | [#439](https://github.com/haram8009/naneozim/issues/439) |
| 1854 | AI 분석 결과 캐싱 구현 | 유지 | [#439](https://github.com/haram8009/naneozim/issues/439) |
| 1855 | 공통 물품 분석 API 구현 | 유지 | [#439](https://github.com/haram8009/naneozim/issues/439) |
| 1856 | 공통 반입 규정 검증 API 구현 | 기존 #267 통합 | [#442](https://github.com/haram8009/naneozim/issues/442) |
| 1862 | 물품 등록 화면 구현 | 유지 | [#440](https://github.com/haram8009/naneozim/issues/440) |
| 1863 | 물품명 포커스 해제 이벤트 구현 | 유지 | [#440](https://github.com/haram8009/naneozim/issues/440) |
| 1864 | 비동기 분석 요청 및 상태 관리 | 유지 | [#440](https://github.com/haram8009/naneozim/issues/440) |
| 1865 | 예상 무게 자동 입력 | 유지 | [#440](https://github.com/haram8009/naneozim/issues/440) |
| 1866 | 총 예상 무게 실시간 계산 | 유지 | [#440](https://github.com/haram8009/naneozim/issues/440) |
| 1867 | 반입 불가능 위치 표시 | 유지 | [#443](https://github.com/haram8009/naneozim/issues/443) |
| 1868 | 조건 코드별 모달 구현 | 한 시트에서 단계 이동 | [#443](https://github.com/haram8009/naneozim/issues/443) |
| 1869 | 등록 버튼 활성화 조건 구현 | 유지 | [#443](https://github.com/haram8009/naneozim/issues/443) |
| 1870 | 분석 실패 및 재시도 UI 구현 | 유지 | [#440](https://github.com/haram8009/naneozim/issues/440) |
| 1874 | 물품명 정규화 및 표준 물품 조회 | 유지 | [#439](https://github.com/haram8009/naneozim/issues/439) |
| 1875 | AI 물품 분석 연동 | 유지 | [#439](https://github.com/haram8009/naneozim/issues/439) |
| 1876 | AI 응답 데이터 검증 | 유지 | [#439](https://github.com/haram8009/naneozim/issues/439) |
| 1877 | 개별 물품 조건 검증 | 유지 | [#442](https://github.com/haram8009/naneozim/issues/442) |
| 1878 | 기존 물품 합산 조건 검증 | 유지 | [#442](https://github.com/haram8009/naneozim/issues/442) |
| 1879 | 추가 조건 데이터 저장 | 유지 | [#442](https://github.com/haram8009/naneozim/issues/442) |
| 1880 | 물품 등록 시 최종 검증 | 유지 | [#442](https://github.com/haram8009/naneozim/issues/442) |
| 1881 | 개인 짐 등록 및 수정 API 연동 | 유지 | [#443](https://github.com/haram8009/naneozim/issues/443) |
| 1887 | 자주 챙기는 짐 등록 추천 모달 | 단일 안내의 저장 버튼 | [#449](https://github.com/haram8009/naneozim/issues/449) |
| 1888 | 복수 물품 일괄 추천 모달 | 후보 수 안내 후 시트 | [#449](https://github.com/haram8009/naneozim/issues/449) |
| 1889 | 종료 여행 물품 선택 화면 | 유지 | [#455](https://github.com/haram8009/naneozim/issues/455) |
| 1890 | 짐 고르기 개인화 추천 영역 | 유지 | [#452](https://github.com/haram8009/naneozim/issues/452) |
| 1891 | 자주 챙기는 짐 전체 추가 화면 | 유지 | [#452](https://github.com/haram8009/naneozim/issues/452) |
| 1892 | 마이페이지 관리 화면 | 메뉴 독립 항목과 전체보기 | [#452](https://github.com/haram8009/naneozim/issues/452) |
| 1893 | 자동 추천 제외 관리 화면 | 유지 | [#452](https://github.com/haram8009/naneozim/issues/452) |
| 1897 | 사용자별 물품 등록 이력 저장 | 유지 | [#448](https://github.com/haram8009/naneozim/issues/448) |
| 1898 | 여행방 기준 중복 집계 방지 | 유지 | [#448](https://github.com/haram8009/naneozim/issues/448) |
| 1899 | 3회 이상 등록 추천 조건 구현 | 유지 | [#448](https://github.com/haram8009/naneozim/issues/448) |
| 1900 | 추천 노출 및 거절 이력 관리 | 유지 | [#448](https://github.com/haram8009/naneozim/issues/448) |
| 1901 | 종료 여행 최초 접근 여부 관리 | 유지 | [#454](https://github.com/haram8009/naneozim/issues/454) |
| 1902 | 자주 챙기는 짐 CRUD 구현 | 유지 | [#451](https://github.com/haram8009/naneozim/issues/451) |
| 1903 | 사용자별 추천 목록 정렬 및 조회 | 유지 | [#451](https://github.com/haram8009/naneozim/issues/451) |
| 1904 | 추천 물품 일괄 등록 구현 | 유지 | [#451](https://github.com/haram8009/naneozim/issues/451) |
| 1910 | 카메라 플로팅 버튼 구현 | 상단 추가 옆으로 변경 | [#458](https://github.com/haram8009/naneozim/issues/458) |
| 1911 | 카메라 및 갤러리 권한 처리 | 유지 | [#458](https://github.com/haram8009/naneozim/issues/458) |
| 1912 | 사진 촬영 및 미리보기 화면 | 유지 | [#458](https://github.com/haram8009/naneozim/issues/458) |
| 1913 | 사진 분석 로딩 화면 | 유지 | [#458](https://github.com/haram8009/naneozim/issues/458) |
| 1914 | 기존 물품 및 신규 물품 분류 화면 | 유지 | [#458](https://github.com/haram8009/naneozim/issues/458) |
| 1915 | 인식 결과 수정 기능 | 유지 | [#458](https://github.com/haram8009/naneozim/issues/458) |
| 1916 | 준비 수량 변경 화면 | 제외. 기존 항목 전체 체크만 검증 | [#461](https://github.com/haram8009/naneozim/issues/461) |
| 1917 | 신규 물품 보관 위치 일괄 선택 | 유지 | [#461](https://github.com/haram8009/naneozim/issues/461) |
| 1918 | 조건별 검증 모달 연동 | 유지 | [#461](https://github.com/haram8009/naneozim/issues/461) |
| 1919 | 사진 분석 처리 결과 화면 | 유지 | [#461](https://github.com/haram8009/naneozim/issues/461) |
| 1923 | 이미지 업로드 및 임시 데이터 관리 | 유지 | [#457](https://github.com/haram8009/naneozim/issues/457) |
| 1924 | 이미지 인식 AI 연동 | 유지 | [#457](https://github.com/haram8009/naneozim/issues/457) |
| 1925 | 인식 물품명 및 수량 응답 검증 | 유지 | [#457](https://github.com/haram8009/naneozim/issues/457) |
| 1926 | 기존 물품 매칭 로직 구현 | 유지 | [#457](https://github.com/haram8009/naneozim/issues/457) |
| 1927 | 기존 물품 준비 수량 변경 | 준비 수량 저장 제외. 기존 체크 재사용 | [#460](https://github.com/haram8009/naneozim/issues/460) |
| 1928 | 신규 물품 일괄 분석 | 유지 | [#460](https://github.com/haram8009/naneozim/issues/460) |
| 1929 | 신규 물품 일괄 등록 | 유지 | [#460](https://github.com/haram8009/naneozim/issues/460) |
| 1930 | 중복 요청 및 수량 중복 합산 방지 | 유지 | [#460](https://github.com/haram8009/naneozim/issues/460) |
| 1931 | 부분 성공 및 실패 처리 | 유지 | [#460](https://github.com/haram8009/naneozim/issues/460) |
| 1932 | 임시 이미지 삭제 처리 | 유지 | [#457](https://github.com/haram8009/naneozim/issues/457) |

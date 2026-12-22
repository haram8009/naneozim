# API와 저장 구조 대조

원문 5~6장과 [OpenAPI](https://github.com/haram8009/naneozim/blob/867e93e/backend/openapi.yaml), [마이그레이션 V1~V17](https://github.com/haram8009/naneozim/tree/867e93e/backend/src/main/resources/db/migration)을 비교했다. 경로와 메서드가 같은 경우에도 본문 및 응답 호환은 별도 검증한다.

## 구현 전에 바로잡을 전제

- 원문 사진 요청의 Long과 분석 예시의 숫자 tripId는 공개 계약과 다르다. URL과 요청 본문은 12자 TripPublicId, 내부 조인은 bigint다. URL과 본문 양쪽에 여행을 지정할 필요가 있는지 검토한다.
- 여행 종료일과 방 폐쇄는 다르다. [멤버 조회](https://github.com/haram8009/naneozim/blob/867e93e/backend/src/main/java/com/naneozim/member/domain/MemberRepository.java)는 폐쇄된 방을 제외하는 조건이 있다. 종료 추천을 위해 폐쇄된 방을 다시 열지 않도록 종료일 경과 후 접근 가능한 방을 기준으로 검토한다.
- 국내선·국제선 공통 규정만 적용한다. 항공사·출발 국가별 판정과 설정 API는 범위에서 제외한다.

## API 21건

경로에서 공통 접두사 /api를 생략했다. 미일치는 유사 기능과의 통합을 검토할 대상이다.

| 원문 요청 | 계약 일치 | 설계 및 검증 메모 |
|---|---|---|
| `POST /trips/{tripId}/items/recognize` | 미일치 | 사진 전송과 매칭만 수행. 저장 요청과 구분하고 전송 전 취소 시 호출 0회 확인 |
| `POST /trips/{tripId}/items/scan-confirm` | 미일치 | 일괄 등록과 처리 중복 방지. 기존 짐 행 ID와 신규 후보 ID를 구분하고 행별 결과 반환 |
| `PATCH /trips/{tripId}/items/{itemId}/packed` | 미일치 | 2라운드 제외. 기존 checkItem으로 항목별 체크 유지 |
| `GET /users/me/favorite-items` | 미일치 | 현재 /me 경로 체계와 통일 검토. 로그인 계정 범위만 조회 |
| `POST /users/me/favorite-items` | 미일치 | 여행방 없이 직접 추가하는 경우의 품목 식별 필요 |
| `POST /users/me/favorite-items/batch` | 미일치 | 여러 즐겨찾기 저장과 여행 짐 일괄 추가는 별도 동작 |
| `PATCH /users/me/favorite-items/{favoriteId}` | 미일치 | 기본값 변경이 기존 여행에 소급되지 않도록 검증 |
| `DELETE /users/me/favorite-items/{favoriteId}` | 미일치 | 추천 제외 설정과 삭제의 일관성 확인 |
| `GET /users/me/item-recommendations` | 미일치 | 현재 여행의 노출 이력 필터를 위한 공개 ID 전달 필요 |
| `POST /users/me/item-recommendations/{itemId}` | 미일치 | 대상 품목과 여행을 식별하고 여러 항목 수락 시 부분 실패 복구 |
| `GET /users/me/recommendation-exclusions` | 미일치 | 본인 제외 목록만 반환 |
| `DELETE /users/me/recommendation-exclusions/{itemId}` | 미일치 | 품목 ID와 제외 이력 ID 혼동 방지 |
| `GET /trips/{tripId}/favorite-candidates` | 미일치 | 여행 종료일 경과와 방 폐쇄 구분. 참여자 접근 권한 재검사 |
| `POST /trips/{tripId}/favorite-review` | 미일치 | 저장 실패 시 처리 완료로 표시하지 않도록 즐겨찾기 저장과 연계 |
| `GET /items/search` | 미일치 | 사전 검색과 suggestCatalogItems의 외부 후보 요청을 분리 |
| `POST /items/analyze` | 미일치 | 위치 미정 조회 허용 및 previewCarriage 연결 검토 |
| `POST /items/analyze/batch` | 미일치 | 같은 이름의 서로 다른 위치와 수량을 요청 행별로 추적 |
| `POST /items/validate` | 미일치 | 여행 및 멤버 문맥 필요. 수정 시 기존 행은 합산에서 제외 |
| `POST /trips/{tripId}/items` | 일치 | createItem 확장 후보. 기존 등록 경로와 추천 집계 중복 방지 |
| `POST /trips/{tripId}/items/batch` | 미일치 | 사진 확정과 추천 전체 추가에서 공통 처리. 실패 행만 재시도 |
| `PATCH /trips/{tripId}/items/{itemId}` | 일치 | updateItem 확장 후보. 수량·위치 변경 후 재판정과 확정 해제 검증 |

## 원문 신규 테이블 후보 10개

| 후보 | 현재 구조와 검토할 점 |
|---|---|
| item_master | V4 catalog_item 재사용 검토. 실제 짐 행과 구분 |
| item_alias | V4 catalog_alias의 별칭 충돌과 정규화 대조 |
| item_condition | 여러 조건이 한 품목에 붙는 관계와 규칙 버전 연결 검토 |
| baggage_rule | V9 carriage_rule 확장 검토. route·location·source_url·effective_date가 이미 존재. 조건별 적용 기간, 출처 변경 이력과 유효 기간 중복 검사 필요 |
| item_analysis_cache | V12 catalog_suggestion은 후보 ID 배열만 저장한다. 판정·추정 무게 캐시로 그대로 사용 불가 |
| user_item_history | 계정·여행·품목 기준 중복 방지. 미연결은 사용자별 정규화 이름 사용 |
| user_favorite_item | 계정·품목별 기본값. 여행에 복사한 후 독립 수정 검증 |
| item_recommendation_history | 노출과 수락·보류를 구분하고 기기 간 중복 노출 확인 |
| item_recommendation_exclusion | 영구 제외와 해당 여행 보류의 적용 기간 분리 |
| trip_review_status | 여행·계정 기준 처리 완료 시점과 저장 실패 시 재시도 검증 |

## 기존 짐 데이터

V5 item의 catalog_item_id, quantity, weight_g, location은 원문의 item_master_id, quantity, unit_weight_g, storage_location에 대응한다. weight_estimated만으로 기본값과 AI 추정을 구분할 수 없다. packed_quantity는 추가하지 않는다. 품목과 위치가 같아도 별도 등록 가능하므로 그 조합으로 짐 행의 유일성을 강제하지 않는다. condition_data, validation_status, registration_source, validated_at은 보존 대상과 기간을 결정한 뒤 저장한다. 과거 데이터의 등록 경로를 임의로 직접 등록으로 간주하면 추천 집계가 왜곡될 수 있다.


## 7라운드 사전 확인 · main 8d1a367

[OpenAPI](https://github.com/haram8009/naneozim/blob/8d1a367/backend/openapi.yaml)의 기존 후보 찾기는 버튼 요청·최대 6초다. 3-A 자동 분석은 별도 동작으로 계약에 명시하고 포커스 이동과 검색 선택의 중복 호출을 검증한다. [서버 기본 설정](https://github.com/haram8009/naneozim/blob/8d1a367/backend/src/main/resources/application.properties)은 GMS 경로다. 실제 운영 환경 값은 별도 확인 대상이다. [베타 운영 문서](https://github.com/haram8009/naneozim/blob/8d1a367/docs/plan/privacy-beta.md)의 비계정 AI 추천 90일 기준과 신규 계정별 직접 저장 목록을 구분한다.

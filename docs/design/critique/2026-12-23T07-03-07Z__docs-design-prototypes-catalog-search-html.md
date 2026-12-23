---
target: docs/design/prototypes/catalog-search.html
p3_count: 1
url:
pr:
title: "품목 선택 · 나너짐 시안"
total_score: 34
max_score: 40
na_heuristics:
p0_count: 0
p1_count: 1
p2_count: 2
heuristics: [{"n":1,"score":4},{"n":2,"score":4},{"n":3,"score":3},{"n":4,"score":3},{"n":5,"score":3},{"n":6,"score":4},{"n":7,"score":3},{"n":8,"score":3},{"n":9,"score":3},{"n":10,"score":4}]
target_identity: "file:D:\\ssafy\\sion\\naneozim\\.claude\\worktrees\\fe625\\docs\\design\\prototypes\\catalog-search.html"
target_fingerprint: "sha256:c18cf00218e3dbbf5b6e33246925be9a6c0617504c1823341bd3f1fe04a358ff"
target_path: "D:\\ssafy\\sion\\naneozim\\.claude\\worktrees\\fe625\\docs\\design\\prototypes\\catalog-search.html"
timestamp: 2026-12-23T07-03-07Z
slug: docs-design-prototypes-catalog-search-html
---
# #625 품목 선택 · Impeccable critique

독립 평가 2건 · 첫 스타일 수정 후 34/40 (Good). 후속 수정에 대한 재채점은 하지 않았다.
기존 후보 시트와 HTML 시안, Chrome 360×740의 다섯 상태를 비교했다. 시연용 메뉴는 제외했다.

## 사용 흐름

짐 이름을 유지하려는 여행자는 별칭과 예상 무게를 한 행에서 비교할 수 있다. 처음 쓰는 사람도 검색 전에 AI 전송 여부를 확인할 수 있다. 이동 중 한 손으로 검색어 일부를 고칠 때 전체 재입력이 가장 큰 마찰이었다.

## Nielsen 평가

상태 가시성 4 · 현실 언어 4 · 사용자 통제 3 · 일관성 3 · 오류 예방 3 · 재인 4 · 효율 3 · 미니멀리즘 3 · 오류 복구 3 · 맥락 도움 4

## All Findings

| ID | 우선순위 | 관찰 | 반영 |
|---|---|---|---|
| F1 | P1 | 이름 변경으로 용량이 사라질 수 있다. | 숫자가 포함된 원명은 변경 칸을 숨기고 적용도 차단했다. |
| F2 | P2 | 다시 검색이 기존 입력을 지운다. | 검색어 수정으로 바꾸고 기존 값과 초점을 유지한다. |
| F3 | P3 | 제목과 첫 안내가 같은 질문이다. | 예시만 남겼다. |
| F4 | P2 | 결과가 나타나면 검색창이 13px 움직인다. | 시트 높이를 고정하고 검색 결과만 스크롤한다. |

기존 후보 시트와 동일하게 첫 항목을 선택하고 확인을 별도로 받는다. 선택한 품목을 확인 버튼의 접근 가능한 이름에도 포함했다. 자동 검사의 dark-glow 1건은 바깥 그림자에서 발생했다. 시안의 불필요한 그림자를 제거했다.

## 검증

Chrome 360×740에서 상태별 검색창 상단이 모두 365px임을 확인했다. 검색어 수정, 재시도, 두 번째 결과 선택, 취소, 10000mAh 보존을 확인했다. 실제 기기 키보드와 서버 연동은 평가하지 않았다.

Questions skipped: delegated run

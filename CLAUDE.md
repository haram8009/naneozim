# naneozim

문서가 어디에 있고 무엇을 따르는지는 [docs/README.md](docs/README.md)를 먼저 본다.

## 문서를 쓸 때

- **결정이 나오면 [docs/decisions/log.md](docs/decisions/log.md)에 한 줄 쓴다.** 그 날짜 표에 `항목 | 결정 | 반영한 곳`으로 추가하고, 반영한 문서(stories, prd, test-scenarios, figma-map)는 같은 커밋에서 고친다. 반영한 문서에는 결정을 다시 쓰지 않고, 바뀐 결과만 적는다.
- 프론트 안에서 끝나는 결정(개발 환경, 빌드, CI, 코드 구조)은 [docs/decisions/fe_log.md](docs/decisions/fe_log.md)에 같은 형식으로 쓴다.
- 결정이 바뀌면 log의 옛 줄 끝에 `→ MM/DD에 바뀜`을 붙이고 새 줄을 쓴다. 취소선으로 옛 결정을 문서 곳곳에 남기지 않는다.
- 정하지 못한 것은 [docs/decisions/open.md](docs/decisions/open.md)에 두고, 정하면 지우고 log로 옮긴다.
- 되돌리기 어려운 기술 결정은 `docs/decisions/adr/`에 ADR로 쓰고, log의 ADR 표에 한 줄 추가한다.
- Figma 화면을 만들거나 상태(`[확정]`·`[대기]` …)를 바꾸면 [docs/design/figma-map.md](docs/design/figma-map.md)를 고친다. 이 문서는 지금 상태만 담고 작업 일지는 쓰지 않는다.
- `/impeccable critique` 기록은 `.impeccable/critique/`에 생기면 `docs/design/critique/`에 복사해 커밋한다. `.impeccable/`의 나머지(mocks, questions)는 작업용이라 커밋하지 않는다.
- 끝난 작업 기록과 백업은 고치지 않고 `docs/archive/`로 옮긴다.
- 새 문서는 docs/의 기존 폴더에 두고 [docs/README.md](docs/README.md) 표에 추가한다.

## 메모리와 위키

- Claude 메모리에는 일하는 방식(Figma 편집 요령, 시안을 두 버전 만들기 등)만 둔다. 제품·화면 결정은 메모리가 아닌 log.md에 쓴다.
- 개인 위키(`~/dev/useAgent/projects/naneozim.md`)는 현재 단계와 다음 할 일만 담고, 결정은 이 저장소를 가리킨다.

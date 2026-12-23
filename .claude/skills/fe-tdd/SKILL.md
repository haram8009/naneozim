---
name: fe-tdd
description: naneozim 프론트 계획(fe-plan 결과)을 테스트 먼저 방식으로 구현한다. 브랜치를 만들고, 가짜 응답과 화면 상태·NT 테스트를 먼저 실패시킨 뒤 구현해 통과시키고, 자동 검사를 돌린다. /fe-issue의 ② 단계이고 따로도 쓴다.
---

# fe-tdd: 계획 → 구현

입력: 이 대화의 계획(fe-plan). 계획이 없으면 먼저 `fe-plan`을 실행한다.

**`superpowers:test-driven-development` 스킬을 불러 그 규칙대로 진행한다.** 테스트가 예상과 다르게 실패하거나 원인을 모르는 오류가 나면 `superpowers:systematic-debugging` 스킬로 넘어간다. Vue 코드는 `vue-best-practices:vue-best-practices`, 테스트는 `vue-testing-best-practices:vue-testing-best-practices`, 스토어는 `vue-pinia-best-practices:vue-pinia-best-practices`를 참고한다(설치된 경우). 아래는 이 프로젝트에서 덧붙는 것만 적는다. 규칙은 `frontend/CLAUDE.md`.

## 시작

```bash
git fetch origin
git switch -c <계획의 브랜치> origin/main
python3 .claude/hooks/claim_issue.py <번호> --branch   # 이슈를 잡고 브랜치에 연결
cd frontend && pnpm install --frozen-lockfile
```

연결하지 않으면 hook이 코드 수정과 커밋을 막는다. 실패하면 이유를 사람에게 알리고 멈춘다(`fe-issue`의 '이슈 잡기'). 이미 그 브랜치에 있으면 그대로 이어서 한다. PR을 나눴으면 지금 PR 범위만 구현한다.

## 순서 (화면이나 컴포넌트 하나씩)

1. **가짜 응답.** 부를 operation의 정상 응답을 `src/mocks/handlers.ts`에 생성 타입으로(`satisfies components['schemas'][…]`) 더한다. 명세에 없는 필드를 넣지 않는다.
2. **테스트 먼저.** 계획한 테스트를 쓴다. 파일은 컴포넌트 폴더 안 `<이름>.spec.ts`, 화면은 `src/pages/__tests__/*.spec.ts`.
   - Vitest + Vue Test Utils. 보이는 글자와 역할(`getByRole`에 해당하는 `find('button')` + 글자)로 찾고 클래스 이름에 기대지 않는다.
   - 화면 상태: 불러오는 중, 비어 있음, 정상, 권한에 따른 모습(방장/멤버, 담당자/다른 멤버, 내 짐/남의 짐).
   - 오류: 이슈와 api.md의 경우마다 `server.use(...)`로 응답을 덮는다. 401은 로그인으로, 404는 정한 화면으로, 409는 토스트와 `latest`로 다시 채우기.
   - 계산: 무게 합계·kg 표시, 'N명, 1명당 N원', 진행률은 함수로 떼어 따로 테스트한다.
   - 폴링: `vi.useFakeTimers()`로 5초 뒤 다시 부르는지, 화면을 떠나면 멈추는지.
   - 이름은 한국어 결과, NT가 있으면 앞에: `it('NT33 담당자가 먼저 정해지면 토스트를 띄운다')`.
3. **실패 확인.** `pnpm test <파일>`로 돌려 **기대한 이유로** 실패하는지 본다(모듈이 없어서가 아니라 기대값이 달라서).
4. **구현.** `frontend/CLAUDE.md`의 계약·오류·화면·구조 규칙대로.
   - Figma 도구를 쓸 수 있으면 `figma:figma-design-to-code`로 그 프레임을 읽고 만든다. 색·간격은 토큰만. 토큰이 없으면 먼저 `src/assets/main.css`의 `@theme`에 Figma 변수 이름으로 더한다(hook이 직접 값을 막는다).
   - 새 컴포넌트는 옆에 `*.stories.ts`를 두고 variant마다 이야기를 둔다.
   - 생성 타입(`src/api/schema.d.ts`)은 고치지 않는다.
5. **통과 확인.** 같은 테스트, 이어서 `pnpm test` 전체.
6. **커밋.** `feat(fe): …` 한국어 50자 안, 한 커밋에 한 이유.

## 자동 검사

PR 범위를 다 구현하면 `frontend/`에서 한 번에 돌린다. CI와 같은 명령이다.

```bash
pnpm lint && pnpm format   # 바뀐 것이 있으면 따로 커밋: style 변경과 기능 변경을 섞지 않는다
pnpm check                 # 타입 생성 · vue-tsc · oxlint/eslint · prettier · vitest
pnpm build
pnpm build-storybook
```

## 구현 중 결정이 필요해지면

계획에 없던 결정이 필요하면 멈추고 `fe-plan`의 3단계처럼 처리한다. 묻지 않고 정한 것이 있으면, 그것이 log·stories·flows에서 바로 따라오는 경우뿐이고 근거를 커밋 본문에 적는다. 새로 정한 것은 같은 PR에서 `docs/decisions/log.md`와 반영한 문서를 고친다.

## 끝난 기준

- 계획한 테스트가 모두 있고, 먼저 실패한 것을 확인한 뒤 지금은 통과한다.
- `pnpm check`, `pnpm build`, `pnpm build-storybook`이 통과한다.
- 커밋이 컨벤션 형식이고, 포맷 변경이 기능 커밋과 섞여 있지 않다.

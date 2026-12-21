---
name: fe-pr
description: naneozim 프론트 작업의 PR 초안을 만들고 멈춘다. 줄 수를 세고, PR 템플릿을 채우고(화면 캡처 포함), 사람이 "올려"라고 하면 push·PR·이슈 체크리스트를 처리한다. $fe-issue의 ⑤ 단계이고 따로도 쓴다.
---

# fe-pr: PR 초안 → 멈춤

저장소 루트의 `AGENTS.md`와 `frontend/CLAUDE.md`에서 관련 프로젝트 규칙을 먼저 읽는다. 명령 예시는 Bash 기준이며 현재 셸에 맞게 실행한다.

**PR은 사람이 읽고 올린다(컨벤션 10장).** 이 스킬은 초안을 보여 주고 멈춘다. 사람이 "올려"라고 하기 전에는 push하지 않는다.

## 1. 확인

```bash
git fetch origin
git diff --stat origin/main...HEAD -- . ':!frontend/src/api/schema.d.ts' ':!frontend/pnpm-lock.yaml' ':!frontend/msw/mockServiceWorker.js'
```

- 바뀐 줄이 400줄을 넘으면(잠금 파일·MSW 워커 제외) 멈추고 나눌 곳을 제안한다.
- 커밋이 컨벤션 형식인지(`feat(fe)` 등), 포맷 커밋이 기능 커밋과 섞이지 않았는지 본다.
- `backend/openapi.yaml`이 바뀌었으면 근거(이슈·log)가 있는지 본다. `schema.d.ts`는 커밋하지 않는다.
- 새로 정한 것이 있으면 `docs/decisions/log.md`와 반영한 문서가 같은 브랜치에 있는지 본다.
- 처음 쓴 도메인 영어 이름이 GLOSSARY에 있는지 본다.
- `fe-verify`의 캡처가 있는지 본다. 없으면 `fe-verify`로 돌아간다.

## 2. 초안

제목은 커밋 형식(`feat(fe): …`). 본문은 [PR 템플릿](../../../.github/pull_request_template.md)의 칸을 모두 채운다.

- `Closes #<번호>`: 이 이슈의 마지막 PR일 때만. 앞 PR은 `Refs #<번호>`.
- **무엇을:** 스토리와 인수 조건, 구현한 화면(Figma 이름), 부르는 operation.
- **확인한 방법:** `fe-verify`의 표, `pnpm check`·`build`·`build-storybook` 결과, MSW로만 확인했는지 실제 API로도 확인했는지. 캡처는 `<!-- 캡처: <화면>-<상태>.png -->` 줄로 자리를 둔다. 4단계에서 `pr-assets`에 올린 뒤 이미지로 바꾼다.
- **같이 봐야 할 것:** API 변경, 새 토큰·공용 컴포넌트, 반드시 지킬 기준 관련 변경, 새 결정, Figma와 다른 점, `fe-review`에서 남은 지적, 걷어내지 않은 가짜 응답. 없으면 '없음'.
- **구현 이유:** 리뷰어가 코드를 설명할 수 있도록, 왜 이렇게 했는지(상태를 어디에 뒀나, 폴링을 어떻게 멈추나 등)를 짧게.
- 끝 줄: `🤖 Generated with Codex`

## 3. 멈춤

초안 전체, 캡처 파일 목록, `git log --oneline origin/main..HEAD`를 보여 주고 **멈춘다.**

## 4. "올려"를 받으면

```bash
git push -u origin <브랜치>
```

캡처는 코드와 이어지지 않는 `pr-assets` 브랜치에 올리고, PR 본문에는 그 커밋에 고정한 raw 주소로 넣는다. 작업 브랜치와 `main`에는 커밋하지 않는다.

```bash
D="$TMPDIR/naneozim-pr-assets"                    # 저장소 밖 임시 worktree
git fetch origin pr-assets
git worktree add --detach "$D" origin/pr-assets
mkdir -p "$D/<폴더>"        # 폴더 = 브랜치에서 종류/를 뺀 이름. 예: feat/s5-my-items → s5-my-items
cp "$TMPDIR/naneozim-verify/<브랜치>/"*.png "$D/<폴더>/"
git -C "$D" add . && git -C "$D" commit -m "docs: <스토리> PR 캡처를 올린다"
git -C "$D" push origin HEAD:pr-assets
SHA=$(git -C "$D" rev-parse HEAD)
git worktree remove "$D"
```

초안의 캡처 자리를 아래 모양으로 바꾼다. 브랜치 이름이 아니라 `$SHA`를 쓴다(나중에 `pr-assets`가 바뀌어도 그림이 그대로다). 같은 묶음은 한 줄에 나란히 둔다.

```html
<img src="https://raw.githubusercontent.com/haram8009/naneozim/<SHA>/<폴더>/<화면>-<상태>.png" alt="<화면> · <상태> · 360" width="300">
```

```bash
curl -s -o /dev/null -w "%{http_code}\n" "<raw 주소>"   # 그림마다 200인지 본다
gh pr create --base main --title "<제목>" --body-file <초안 파일>
```

- 이슈 본문의 FE 체크리스트에서 이 PR이 끝낸 항목을 체크한다(`gh issue edit <번호> --body-file`).
- PR 주소를 알린다. 머지는 하지 않는다(상대 승인 1개가 필요하다, 컨벤션 3장).

## 끝난 기준

- 400줄 이하이고 템플릿 세 칸이 채워진 초안을 캡처 목록과 함께 보여 주고 멈췄다.
- "올려"를 받은 경우에만 PR이 생겼고, 본문의 캡처가 `pr-assets` 커밋 주소로 열리며(200), 이슈 체크리스트가 맞게 체크됐다.

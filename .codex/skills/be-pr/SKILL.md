---
name: be-pr
description: naneozim 백엔드 작업의 PR 초안을 만들고 멈춘다. 줄 수를 세고, PR 템플릿을 채우고, 사람이 "올려"라고 하면 push·PR·이슈 체크리스트를 처리한다. $be-issue의 ⑤ 단계이고 따로도 쓴다.
---

# be-pr: PR 초안 → 멈춤

저장소 루트의 `AGENTS.md`와 `backend/CLAUDE.md`에서 관련 프로젝트 규칙을 먼저 읽는다. 명령 예시는 Bash 기준이며 현재 셸에 맞게 실행한다.

**PR은 사람이 읽고 올린다(컨벤션 10장).** 이 스킬은 초안을 보여 주고 멈춘다. 사람이 "올려"라고 하기 전에는 push하지 않는다.

## 1. 확인

```bash
git fetch origin
git diff --stat origin/main...HEAD -- . ':!**/db/migration/**'
```

- 바뀐 줄이 400줄을 넘으면(마이그레이션 데이터 제외) 멈추고 나눌 곳을 제안한다.
- 커밋이 컨벤션 형식인지, 포맷 커밋이 기능 커밋과 섞이지 않았는지 본다.
- 새로 정한 것이 있으면 `docs/decisions/log.md`와 반영한 문서가 같은 브랜치에 있는지 본다.
- 처음 만든 엔티티의 영어 이름이 GLOSSARY에 있는지 본다.

## 2. 초안

제목은 커밋 형식(`feat(be): …`). 본문은 [PR 템플릿](../../../.github/pull_request_template.md)의 칸을 모두 채운다.

- `Closes #<번호>`: 이 이슈의 마지막 PR일 때만. 앞 PR은 `Refs #<번호>`.
- **무엇을:** 스토리와 인수 조건, 구현한 operation.
- **확인한 방법:** `be-verify`의 표와 `./gradlew check` 결과.
- **같이 봐야 할 것:** API 변경, 마이그레이션, 반드시 지킬 기준 관련 변경, 새 결정, `be-review`에서 남은 지적. 없으면 '없음'.
- **구현 이유:** 리뷰어가 코드를 설명할 수 있도록, 왜 이렇게 했는지(잠금 방식, 쿼리 모양 등)를 짧게.
- 끝 줄: `🤖 Generated with Codex`

## 3. 멈춤

초안 전체와 `git log --oneline origin/main..HEAD`를 보여 주고 **멈춘다.**

## 4. "올려"를 받으면

```bash
git push -u origin <브랜치>
gh pr create --base main --title "<제목>" --body-file <초안 파일>
```

- 이슈 본문의 BE 체크리스트에서 이 PR이 끝낸 항목을 체크한다(`gh issue edit <번호> --body-file`).
- PR 주소를 알린다. 머지는 하지 않는다(상대 승인 1개가 필요하다, 컨벤션 3장).

## 끝난 기준

- 400줄 이하이고 템플릿 세 칸이 채워진 초안을 보여 주고 멈췄다.
- "올려"를 받은 경우에만 PR이 생겼고, 이슈 체크리스트가 맞게 체크됐다.

#!/usr/bin/env bash
# 직전 앱이 새 스키마에서도 도는지 본다 (#205).
# 기준 커밋(직전 main)의 백엔드 테스트를, 지금 작업 트리의 Flyway 마이그레이션으로 만든 DB에서 돌린다.
# 직전 앱이 쓰는 테이블·컬럼을 지우거나 바꾸면 그 테스트가 실패한다. 마이그레이션이 그대로면 건너뛴다.
# 쓰는 법: bash infra/tests/schema-compat.sh <기준 커밋>   (Docker가 필요하다: Testcontainers)
set -euo pipefail
base=${1:?기준 커밋을 준다. 예: origin/main}
root=$(git rev-parse --show-toplevel)
rel=backend/src/main/resources/db/migration
if git -C "$root" diff --quiet "$base" -- "$rel" &&
  [[ -z $(git -C "$root" ls-files --others --exclude-standard -- "$rel") ]]; then
  echo "No migration change from $base: schema compatibility check skipped."
  exit 0
fi
migrations="$root/$rel"
# Windows(Git Bash)에서는 Java가 읽을 수 있는 경로로 바꾼다.
if command -v cygpath > /dev/null; then migrations=$(cygpath -m "$migrations"); fi
work=$(mktemp -d)
cleanup() {
  git -C "$root" worktree remove --force "$work/prev" 2> /dev/null || true
  rm -rf "$work"
}
trap cleanup EXIT
git -C "$root" worktree add --detach --quiet "$work/prev" "$base"
cd "$work/prev/backend"
if ! SPRING_FLYWAY_LOCATIONS="filesystem:$migrations" ./gradlew test --rerun --continue --quiet; then
  echo "The app at $base fails on the new schema. Split the migration (infra/README.md '스키마 변경과 복구')." >&2
  exit 1
fi
echo "The app at $base passes its tests on the new schema."

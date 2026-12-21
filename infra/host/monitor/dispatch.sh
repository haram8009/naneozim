#!/usr/bin/env bash
# production-monitor 워크플로를 수동 실행(workflow_dispatch)으로 부른다.
# GitHub 예약 실행이 이 저장소에서 돌지 않아(#330) 서버 타이머가 10분마다 대신 부른다.
# 검사와 Discord 알림은 워크플로가 GitHub 러너에서 한다. 서버 전체가 멈추면 이 호출도 멈춘다.
set -euo pipefail

token=${MONITOR_DISPATCH_TOKEN:-}
[[ -n $token ]] || { echo 'dispatch: MONITOR_DISPATCH_TOKEN이 비어 있다' >&2; exit 1; }
repo=${MONITOR_REPO:-haram8009/naneozim}
url="https://api.github.com/repos/$repo/actions/workflows/production-monitor.yml/dispatches"

# 토큰이 프로세스 목록에 보이지 않게 헤더는 표준 입력의 curl 설정으로 넘긴다
code=$(printf 'header = "Authorization: Bearer %s"\n' "$token" \
  | curl --config - -sS -o /dev/null -w '%{http_code}' --max-time 20 -X POST \
      -H 'Accept: application/vnd.github+json' -H 'X-GitHub-Api-Version: 2022-11-28' \
      --data '{"ref":"main"}' "$url") || code=000

if [[ $code != 204 ]]; then
  echo "dispatch: production-monitor 호출 실패(HTTP $code). 401이면 토큰 만료를 확인한다" >&2
  exit 1
fi

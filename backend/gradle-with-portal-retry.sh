#!/usr/bin/env bash
set -eu

max_attempts=${GRADLE_PORTAL_MAX_ATTEMPTS:-1}
error_log=$(mktemp)
trap 'rm -f "$error_log"' EXIT

for ((attempt = 1; attempt <= max_attempts; attempt++)); do
    if ./gradlew --no-daemon "$@" 2>"$error_log"; then
        cat "$error_log" >&2
        exit 0
    else
        status=$?
    fi
    cat "$error_log" >&2

    if ((attempt == max_attempts)) || ! awk '
        /Could not GET / { portal = /Could not GET .https:\/\/plugins[.]gradle[.]org\//; next }
        /Received status code / && portal && /Received status code 502 / { found = 1 }
        { portal = 0 }
        END { exit !found }
    ' "$error_log"; then
        exit "$status"
    fi

    delay=$((attempt * 10))
    printf 'Gradle Plugin Portal returned HTTP 502 (attempt %d/%d). Retrying in %d seconds.\n' \
        "$attempt" "$max_attempts" "$delay" >&2
    sleep "$delay"
done

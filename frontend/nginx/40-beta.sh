#!/bin/sh
set -eu
export LC_ALL=C
key=
case "${POSTHOG_KEY:-}" in
  phc_?*) case "${POSTHOG_KEY#phc_}" in
    *[!a-zA-Z0-9]*) ;;
    *) key=$POSTHOG_KEY ;;
  esac ;;
esac
printf '%s' "$key" > /usr/share/nginx/html/beta-key.txt

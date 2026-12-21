#!/usr/bin/env bash
set -euo pipefail

BASE_URL=${BASE_URL:-http://localhost:8080}
URL="$BASE_URL/api/items/item-1001"
export URL

curl -fsS "$URL" >/dev/null
sleep 2
results=$(seq 1 40 | xargs -P 40 -I '{}' sh -c 'curl -sS -o /dev/null -w "%{http_code}\n" "$URL"')
printf '%s\n' "$results" | sort | uniq -c
grep -qx 200 <<<"$results"
grep -qx 429 <<<"$results"
if grep -qvE '^(200|429)$' <<<"$results"; then
  printf '出现非预期 HTTP 状态码\n' >&2
  exit 1
fi
sleep 2
curl -fsS "$URL" >/dev/null
printf 'PASS 限流触发，窗口重置后商品查询恢复\n'

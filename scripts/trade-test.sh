#!/usr/bin/env bash
set -euo pipefail

base_url=${BASE_URL:-http://localhost:8080}
item_id=${ITEM_ID:-item-1001}
buyer_id=${BUYER_ID:-buyer-1001}
buyer_password=${BUYER_PASSWORD:-BuyerDemo!2026}
seller_password=${SELLER_PASSWORD:-SellerDemo!2026}
order_id=''

login() {
  curl -fsS -X POST "$base_url/api/users/login" -H 'Content-Type: application/json' \
    -d "$(jq -cn --arg user "$1" --arg password "$2" '{userId:$user,password:$password}')" |
    jq -er .accessToken
}

buyer_token=$(login "$buyer_id" "$buyer_password")
item=$(curl -fsS "$base_url/api/items/$item_id")
jq -e '.onSale == true' <<<"$item" >/dev/null
other_seller=seller-1002
if [[ $(jq -er .sellerId <<<"$item") == "$other_seller" ]]; then
  other_seller=seller-1001
fi
other_token=$(login "$other_seller" "$seller_password")

expect_status() {
  local expected=$1 method=$2 path=$3 token=$4
  shift 4
  local response status
  response=$(curl -sS -w $'\n%{http_code}' -X "$method" "$base_url$path" \
    -H "Authorization: Bearer $token" "$@")
  status=${response##*$'\n'}
  if [[ $status != "$expected" ]]; then
    printf '预期 HTTP %s，实际 %s：%s\n' "$expected" "$status" "$path" >&2
    return 1
  fi
  printf '%s' "${response%$'\n'*}"
}

cleanup() {
  if [[ -n $order_id ]]; then
    expect_status 200 POST "/api/orders/$order_id/cancel" "$buyer_token" >/dev/null ||
      printf '库存清理失败，请重试取消订单 %s\n' "$order_id" >&2
  fi
}
trap cleanup EXIT

payload=$(jq -cn --arg item "$item_id" '{itemId:$item,buyerId:"forged-buyer"}')
created=$(expect_status 201 POST /api/orders "$buyer_token" -H 'Content-Type: application/json' -d "$payload")
order_id=$(jq -er .id <<<"$created")
jq -e --arg buyer "$buyer_id" '.buyerId == $buyer and .status == "PENDING_PAYMENT"' <<<"$created" >/dev/null
printf 'PASS 下单使用 JWT 身份，忽略伪造的买家 ID\n'
curl -fsS "$base_url/api/items/$item_id" | jq -e '.onSale == false' >/dev/null
expect_status 409 POST /api/orders "$buyer_token" -H 'Content-Type: application/json' -d "$payload" >/dev/null
printf 'PASS 库存锁定及重复下单冲突\n'
expect_status 403 GET "/api/orders/$order_id" "$other_token" >/dev/null
expect_status 403 POST "/api/orders/$order_id/ship" "$other_token" >/dev/null
expect_status 409 POST "/api/orders/$order_id/receive" "$buyer_token" >/dev/null
printf 'PASS 越权读取、越权发货和非法状态流转\n'
expect_status 200 POST "/api/orders/$order_id/cancel" "$buyer_token" | jq -e '.status == "CANCELLED"' >/dev/null
expect_status 200 POST "/api/orders/$order_id/cancel" "$buyer_token" >/dev/null
curl -fsS "$base_url/api/items/$item_id" | jq -e '.onSale == true' >/dev/null
order_id=''
printf 'PASS 取消订单、重复取消及库存恢复\n'

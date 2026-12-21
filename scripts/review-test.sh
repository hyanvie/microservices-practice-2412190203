#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."
base=${BASE_URL:-http://localhost:8080}
title="review-test-$(cat /proc/sys/kernel/random/uuid)"
item=""
order=''
new_user="test-$(cat /proc/sys/kernel/random/uuid)"
new_password="Test-$(cat /proc/sys/kernel/random/uuid)"
login() {
  curl -fsS -X POST "$base/api/users/login" -H 'Content-Type: application/json' \
    -d "$(jq -cn --arg user "$1" --arg password "$2" '{userId:$user,password:$password}')" | jq -er .accessToken
}
buyer=$(login buyer-1001 "${BUYER_PASSWORD:-BuyerDemo!2026}")
seller=$(login seller-1001 "${SELLER_PASSWORD:-SellerDemo!2026}")
other=$(login seller-1002 "${SELLER_PASSWORD:-SellerDemo!2026}")
assert_status() {
  local wanted=$1 method=$2 path=$3 token=$4 response status
  shift 4
  local auth=()
  if [[ -n "$token" ]]; then
    auth=(-H "Authorization: Bearer $token")
  fi
  response=$(curl -sS -w $'\n%{http_code}' -X "$method" "$base$path" "${auth[@]}" "$@")
  status=${response##*$'\n'}
  if [[ "$status" != "$wanted" ]]; then
    printf 'Expected HTTP %s, got %s: %s\n' "$wanted" "$status" "$path" >&2
    return 1
  fi
  printf '%s' "${response%$'\n'*}"
}
cleanup() {
  docker compose exec -T user-db mysql -uuser_user -puser_pass secondlight_user -e "DELETE FROM user_credentials WHERE user_id='$new_user'; DELETE FROM users WHERE id='$new_user'" >/dev/null
  if [[ -n "$order" ]]; then
    docker compose exec -T review-db mysql -ureview_user -preview_pass secondlight_review -e "DELETE FROM reviews WHERE order_id='$order'" >/dev/null
    docker compose exec -T order-db mysql -uorder_user -porder_pass secondlight_order -e "DELETE FROM orders WHERE id='$order'" >/dev/null
  fi
  if [[ -n "$item" ]]; then
    docker compose exec -T item-db mysql -uitem_user -pitem_pass secondlight_item -e "DELETE FROM item_reservations WHERE item_id='$item'; DELETE FROM items WHERE id='$item'" >/dev/null
  fi
}
trap cleanup EXIT
registration=$(jq -cn --arg user "$new_user" --arg password "$new_password" '{userId:$user,password:$password,role:"BUYER"}')
assert_status 400 POST /api/users/register '' -H 'Content-Type: application/json' -d "$(jq '.role = "ADMIN"' <<<"$registration")" >/dev/null
assert_status 201 POST /api/users/register '' -H 'Content-Type: application/json' -d "$registration" >/dev/null
assert_status 409 POST /api/users/register '' -H 'Content-Type: application/json' -d "$registration" >/dev/null
registered=$(login "$new_user" "$new_password")
assert_status 200 GET /api/users/buyer/profile "$registered" | jq -e --arg user "$new_user" '.userId == $user' >/dev/null
echo 'PASS registration / login / duplicate / admin role rejected'

publish=$(jq -cn --arg title "$title" '{title:$title,price:1.00}')
assert_status 403 POST /api/items "$buyer" -H 'Content-Type: application/json' -d "$publish" >/dev/null
item=$(assert_status 201 POST /api/items "$seller" -H 'Content-Type: application/json' -d "$publish" | jq -er .id)
assert_status 200 GET "/api/items?keyword=$title" '' | jq -e --arg item "$item" 'any(.[]; .id == $item)' >/dev/null
assert_status 403 PATCH "/api/items/$item/availability?onSale=false" "$other" >/dev/null
assert_status 200 PATCH "/api/items/$item/availability?onSale=false" "$seller" | jq -e '.onSale == false' >/dev/null
assert_status 200 PATCH "/api/items/$item/availability?onSale=true" "$seller" | jq -e '.onSale == true' >/dev/null
echo 'PASS publish / search / seller ownership / availability'

order=$(assert_status 201 POST /api/orders "$buyer" -H 'Content-Type: application/json' -d "$(jq -cn --arg item "$item" '{itemId:$item}')" | jq -er .id)
assert_status 200 GET /api/orders/mine/bought "$buyer" | jq -e --arg order "$order" 'any(.[]; .id == $order)' >/dev/null
assert_status 200 GET /api/orders/mine/sold "$seller" | jq -e --arg order "$order" 'any(.[]; .id == $order)' >/dev/null
assert_status 200 GET /api/orders/mine/sold "$other" | jq -e --arg order "$order" 'all(.[]; .id != $order)' >/dev/null
assert_status 409 PATCH "/api/items/$item/availability?onSale=true" "$seller" >/dev/null
echo 'PASS order lists / reserved item relist blocked'
payload=$(jq -cn --arg order "$order" '{orderId:$order,rating:5,comment:"Course review test"}')
review() {
  assert_status "$1" POST /api/reviews "$2" -H 'Content-Type: application/json' -d "$payload"
}
review 401 '' >/dev/null
review 409 "$buyer" >/dev/null
review 403 "$other" >/dev/null
echo 'PASS 401 / 409 incomplete / 403 nonparticipant'
assert_status 200 POST "/api/orders/$order/pay" "$buyer" | jq -e '.status == "PENDING_SHIPMENT"' >/dev/null
assert_status 200 POST "/api/orders/$order/ship" "$seller" | jq -e '.status == "SHIPPED"' >/dev/null
assert_status 200 POST "/api/orders/$order/receive" "$buyer" | jq -e '.status == "COMPLETED"' >/dev/null
review 201 "$buyer" | jq -e '.reviewerId == "buyer-1001" and .revieweeId == "seller-1001" and .rating == 5' >/dev/null
review 409 "$buyer" >/dev/null
review 201 "$seller" | jq -e '.reviewerId == "seller-1001" and .revieweeId == "buyer-1001"' >/dev/null
assert_status 200 GET /api/reviews/users/seller-1001 '' | jq -e --arg order "$order" 'any(.[]; .orderId == $order)' >/dev/null
assert_status 200 GET /api/reviews/users/seller-1001/summary '' | jq -e '.reviewCount >= 1 and .averageRating >= 1' >/dev/null
echo 'PASS completed order / buyer and seller review / duplicate conflict / review query'

#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/.."
export ORDER_ACCESS_LOG_ENABLED=true
buyer_login=${BUYER_ID:-buyer-1001}
buyer_password=${BUYER_PASSWORD:-BuyerDemo!2026}
item_id=${ITEM_ID:-item-1001}
run_id="week12-$(date -u +%Y%m%dT%H%M%S)-$(cat /proc/sys/kernel/random/uuid | cut -c1-8)"
base_url=${BASE_URL:-}
access_log=/tmp/secondlight-order-access/access.log
attempts=30
delay=2

fail() {
  printf 'FAIL %s\n' "$*" >&2
  exit 1
}

request() {
  local path=$1
  shift
  curl --silent --show-error --fail --max-time 5 "$@" "$base_url$path"
}

get_order() {
  request "/api/orders/$1" -H "Authorization: Bearer $token"
}

set_scale() {
  local count=$1
  printf '$ docker compose up -d --scale order-service=%s gateway-service\n' "$count"
  timeout 120s docker compose up -d --scale "order-service=$count" gateway-service
}

wait_instances() {
  local count=$1 attempt container ip ready
  for ((attempt = 1; attempt <= attempts; attempt++)); do
    mapfile -t instances < <(docker compose ps -q order-service)
    ready=0
    for container in "${instances[@]}"; do
      ip=$(docker inspect -f '{{range .NetworkSettings.Networks}}{{.IPAddress}}{{end}}' "$container")
      if docker compose exec -T nacos curl -fsS --max-time 3 "http://$ip:8082/actuator/health" 2>/dev/null |
        jq -e '.status == "UP"' >/dev/null; then
        ready=$((ready + 1))
      fi
    done
    if [[ ${#instances[@]} -eq $count && $ready -eq $count ]]; then
      printf 'PASS %s 个订单实例就绪（第 %s 次检查）\n' "$count" "$attempt"
      return
    fi
    sleep "$delay"
  done
  fail "等待 $count 个订单实例就绪超时"
}

login() {
  local payload attempt result
  payload=$(jq -cn --arg user "$buyer_login" --arg password "$buyer_password" '{userId:$user,password:$password}')
  for ((attempt = 1; attempt <= attempts; attempt++)); do
    if result=$(request /api/users/login -H 'Content-Type: application/json' -d "$payload" 2>/dev/null) &&
      token=$(jq -er '.accessToken | select(type == "string" and length > 0)' <<<"$result"); then
      printf 'PASS 网关登录（第 %s 次检查）\n' "$attempt"
      return
    fi
    sleep "$delay"
  done
  fail "等待网关登录超时"
}

wait_order_route() {
  local attempt status
  for ((attempt = 1; attempt <= attempts; attempt++)); do
    if status=$(curl -sS --max-time 5 -o /dev/null -w '%{http_code}' \
      -H "Authorization: Bearer $token" "$base_url/api/orders/$run_id" 2>/dev/null) &&
      [[ $status == 404 ]]; then
      printf 'PASS 网关订单路由就绪（第 %s 次检查）\n' "$attempt"
      return
    fi
    sleep "$delay"
  done
  fail "等待网关订单路由超时"
}

order_fields() {
  jq -ce '{id,itemId,buyerId,status}'
}

create_order() {
  local marker=$1 payload response body code
  payload=$(jq -cn --arg item "$item_id" --arg buyer "$buyer_login" '{itemId:$item,buyerId:$buyer}')
  response=$(request /api/orders -H "Authorization: Bearer $token" -H 'Content-Type: application/json' \
    -d "$payload" -w $'\n%{http_code}') || fail "创建订单请求失败，未自动重试写入"
  code=${response##*$'\n'}
  body=${response%$'\n'*}
  [[ $code == 201 ]] || fail "创建订单预期 HTTP 201，实际 $code"
  jq -ce --arg item "$item_id" --arg buyer "$buyer_login" '
    select((.id | type == "string" and length > 0) and .itemId == $item and
           .buyerId == $buyer and .status == "PENDING_PAYMENT") | {id,itemId,buyerId,status}
  ' <<<"$body"
}

wait_matching_order() {
  local expected=$1 label=$2 required=${3:-1} id actual attempt consecutive=0
  id=$(jq -r .id <<<"$expected")
  for ((attempt = 1; attempt <= attempts; attempt++)); do
    if actual=$(get_order "$id" 2>/dev/null | order_fields) && [[ $actual == "$expected" ]]; then
      consecutive=$((consecutive + 1))
      if [[ $consecutive -eq $required ]]; then
        printf 'PASS %s GET %s（第 %s 次检查，连续 %s 次通过）\n' "$label" "$actual" "$attempt" "$required"
        return
      fi
    else
      consecutive=0
    fi
    sleep "$delay"
  done
  fail "$label 未从网关读回预期记录 $id"
}

instance_read_log() {
  docker exec "$1" grep -m 1 -Fx "GET /api/orders/$2 200" "$access_log" 2>/dev/null
}

printf '\n[1/4] 单实例基线 %s\n' "$run_id"
set_scale 1
wait_instances 1
original=${instances[0]}
printf '原容器 ID %s\n' "$original"
if [[ -z $base_url ]]; then
  base_url="http://$(docker compose port gateway-service 8080)"
fi
printf '网关入口 %s\n' "$base_url"
login
wait_order_route
order_a=$(create_order "${run_id}-baseline")
id_a=$(jq -r .id <<<"$order_a")
printf 'PASS 新建原订单 HTTP 201 %s\n' "$order_a"
wait_matching_order "$order_a" 基线
baseline_reads=$(docker exec "$original" grep -Fxc "GET /api/orders/$id_a 200" "$access_log")

printf '\n[2/4] 双实例转发\n'
set_scale 2
wait_instances 2
if [[ ${instances[0]} == "$original" ]]; then
  replica=${instances[1]}
elif [[ ${instances[1]} == "$original" ]]; then
  replica=${instances[0]}
else
  fail "扩容后未保留原容器 $original"
fi
printf '新增容器 ID %s\n' "$replica"
for ((attempt = 1; attempt <= attempts; attempt++)); do
  if actual=$(get_order "$id_a" 2>/dev/null | order_fields) && [[ $actual == "$order_a" ]] &&
    original_reads=$(docker exec "$original" grep -Fxc "GET /api/orders/$id_a 200" "$access_log") &&
    [[ $original_reads -gt $baseline_reads ]] &&
    original_log=$(instance_read_log "$original" "$id_a") &&
    replica_log=$(instance_read_log "$replica" "$id_a"); then
    printf 'PASS 第 %s 次网关查询后，两实例均有成功读取日志\n' "$attempt"
    printf '%s %s\n%s %s\n' "$original" "$original_log" "$replica" "$replica_log"
    break
  fi
  sleep "$delay"
done
[[ $attempt -le $attempts ]] || fail "未观察到两个实例均成功处理网关查询"

printf '\n[3/4] 停止原实例\n'
printf '$ docker stop %s\n' "$original"
timeout 40s docker stop "$original"
wait_instances 1
[[ ${instances[0]} == "$replica" ]] || fail "剩余容器不是新增实例"
wait_matching_order "$order_a" 停止后原订单 3
request "/api/orders/$id_a/cancel" -X POST -H "Authorization: Bearer $token" >/dev/null
order_b=$(create_order "${run_id}-survivor")
id_b=$(jq -r .id <<<"$order_b")
[[ $id_a != "$id_b" ]] || fail "新旧订单 ID 重复"
printf 'PASS 剩余实例创建订单 HTTP 201 %s\n' "$order_b"
wait_matching_order "$order_b" 停止后新订单
printf '剩余容器 %s %s\n' "$replica" "$(instance_read_log "$replica" "$id_b")"
request "/api/orders/$id_b/cancel" -X POST -H "Authorization: Bearer $token" >/dev/null

printf '\n[4/4] 恢复原实例并缩容\n'
printf '$ docker start %s\n' "$original"
timeout 40s docker start "$original"
wait_instances 2
set_scale 1
wait_instances 1
printf '缩容保留容器 %s\n' "${instances[0]}"
wait_matching_order "$order_a" 缩容后原订单
wait_matching_order "$order_b" 缩容后新订单
printf '\nPASS 四个阶段全部通过 %s\n' "$run_id"

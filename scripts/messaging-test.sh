#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/.."
started_at="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
for attempt in {1..60}; do
  if docker compose exec -T nacos curl --fail --silent --max-time 2     http://order-service:8082/actuator/health >/dev/null 2>&1 &&
    docker compose exec -T rabbitmq rabbitmqctl -q list_queues name consumers 2>/dev/null |
      awk '$1 == "secondlight.user.order-created.notifications" && $2 > 0 { found = 1 } END { exit !found }'; then
    break
  fi
  if [[ "$attempt" == 60 ]]; then
    printf '订单服务或通知消费者未就绪。\n' >&2
    exit 1
  fi
  sleep 2
done

for attempt in {1..30}; do
  result="$(docker compose exec -T nacos curl --silent --show-error --max-time 15 --write-out $'\n%{http_code}' \
    -H 'Content-Type: application/json' \
    -d '{"itemId":"item-1001","buyerId":"week11-messaging-demo"}' \
    http://order-service:8082/api/orders)"
  status="${result##*$'\n'}"
  if [[ "$status" == 201 ]]; then
    break
  fi
  if [[ "$status" != 503 || "$attempt" == 30 ]]; then
    printf '创建订单失败，HTTP %s\n' "$status" >&2
    exit 1
  fi
  sleep 2
done

order_id="$(printf '%s' "${result%$'\n'*}" | python3 -c 'import json, sys; print(json.load(sys.stdin)["id"])')"
printf 'HTTP 201 orderId=%s\n' "$order_id"
docker compose exec -T nacos curl --fail --silent --show-error -X POST \
  -H 'X-User-Id: week11-messaging-demo' "http://order-service:8082/api/orders/$order_id/cancel" >/dev/null
for _ in {1..30}; do
  published="$(docker compose logs --since "$started_at" --no-color order-service |
    grep -F "OrderCreated published eventId=$order_id orderId=$order_id" || true)"
  consumed="$(docker compose logs --since "$started_at" --no-color user-service |
    grep -F "OrderCreated consumed eventId=$order_id orderId=$order_id" || true)"
  if [[ -n "$published" && -n "$consumed" ]]; then
    printf '%s\n%s\n' "$published" "$consumed"
    exit 0
  fi
  sleep 2
done
printf '未找到订单 %s 对应的完整发布与消费日志。\n' "$order_id" >&2
exit 1

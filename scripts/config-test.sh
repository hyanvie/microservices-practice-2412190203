#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 2 ]]; then
  echo "用法：bash scripts/config-test.sh <商品日志级别> <订单日志级别>" >&2
  exit 2
fi

cd "$(dirname "${BASH_SOURCE[0]}")/.."

check_level() {
  local service=$1 port=$2 expected=$3 response container identity
  local logger=com.zjgsu.hyh.service

  for ((attempt = 1; attempt <= 30; attempt++)); do
    if response=$(docker compose exec -T nacos curl -fsS --max-time 3 \
      "http://${service}:${port}/actuator/loggers/${logger}" 2>/dev/null) &&
      jq -e --arg level "$expected" \
        '.configuredLevel == $level and .effectiveLevel == $level' <<<"$response" >/dev/null; then
      container=$(docker compose ps -q "$service")
      if [[ -z "$container" ]]; then
        printf 'FAIL %s 未找到运行中的容器\n' "$service" >&2
        return 1
      fi
      identity=$(docker inspect --format '{{.Id}} {{.State.StartedAt}} {{.Image}}' "$container")
      printf 'PASS %s %s %s\n' "$service" "$logger" "$response"
      printf '  容器 ID、启动时间、镜像 ID：%s\n' "$identity"
      return
    fi
    sleep 2
  done

  printf 'FAIL %s 期望 %s，最后响应 %s\n' "$service" "$expected" "${response:-无}" >&2
  return 1
}

check_level item-service 8081 "$1"
check_level order-service 8082 "$2"

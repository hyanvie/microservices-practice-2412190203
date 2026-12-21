# 微服务接口文档

服务统一通过网关 `http://localhost:8080` 访问。登录后将返回的 `accessToken` 写入请求头 `Authorization: Bearer <token>`。

| 方法 | 路径 | 权限 | 成功响应 |
| --- | --- | --- | --- |
| POST | `/api/users/register` | 公开（仅 BUYER 或 SELLER） | 201 |
| POST | `/api/users/login` | 公开 | 200，Token |
| GET | `/api/items?keyword=教材` | 公开 | 200，最近最多 100 条匹配可售商品 |
| POST | `/api/items` | 卖家 | 201，新商品 |
| PATCH | `/api/items/{itemId}/availability?onSale=false` | 商品属主 | 200，更新状态 |
| GET | `/api/items/{itemId}` | 公开 | 200，商品详情 |
| POST | `/api/orders` | 买家 | 201，新订单 |
| GET | `/api/orders/mine/bought` | 已登录 | 200，本人买入订单 |
| GET | `/api/orders/mine/sold` | 已登录 | 200，本人卖出订单 |
| GET | `/api/orders/{id}` | 买家或该订单卖家 | 200，订单详情 |
| POST | `/api/orders/{id}/pay` | 订单买家 | 200，待发货 |
| POST | `/api/orders/{id}/ship` | 订单卖家 | 200，已发货 |
| POST | `/api/orders/{id}/receive` | 订单买家 | 200，已完成 |
| POST | `/api/orders/{id}/cancel` | 订单买家 | 200，已取消 |
| POST | `/api/reviews` | 已完成订单的买家或卖家 | 201，新评价 |
| GET | `/api/reviews/users/{userId}/summary` | 公开 | 200，评价总数与平均分 |
| GET | `/api/reviews/users/{userId}` | 公开 | 200，最近最多 100 条收到的评价 |

登录请求包含 `userId`、`password`；创建订单请求包含 `itemId`，网关根据 JWT 确定买家身份。
订单响应包含 `id`、`itemId`、`buyerId`、`sellerId`、`price`、`status`、`createdAt`。

## 异常响应

| HTTP 状态码 | 触发条件 |
| --- | --- |
| 401 | 未登录或 Token 无效 |
| 403 | 角色或订单归属不匹配 |
| 404 | 商品详情或订单不存在 |
| 409 | 商品不可购买、重复锁定库存、非法订单状态 |
| 429 | 网关商品查询超过限流阈值，等待 `Retry-After` 后重试 |
| 503 | 商品服务不可用或库存释放失败 |

## 现场请求示例

在 WSL Ubuntu 中执行，需提前启动 Compose。账号使用 README 中的课程演示账号。

```bash
BASE_URL=http://localhost:8080
read -rsp '买家密码: ' BUYER_PASSWORD; echo
BUYER_TOKEN=$(curl -fsS -X POST "$BASE_URL/api/users/login" \
  -H 'Content-Type: application/json' \
  -d "$(jq -cn --arg password "$BUYER_PASSWORD" '{userId:"buyer-1001",password:$password}')" | jq -er .accessToken)
curl -fsS "$BASE_URL/api/items/item-1001" | jq .
ORDER_ID=$(curl -fsS -X POST "$BASE_URL/api/orders" \
  -H "Authorization: Bearer $BUYER_TOKEN" -H 'Content-Type: application/json' \
  -d '{"itemId":"item-1001"}' | jq -er .id)
curl -i "$BASE_URL/api/orders/$ORDER_ID" -H "Authorization: Bearer $BUYER_TOKEN"
curl -i -X POST "$BASE_URL/api/orders" \
  -H "Authorization: Bearer $BUYER_TOKEN" -H 'Content-Type: application/json' \
  -d '{"itemId":"item-1001"}'
curl -i -X POST "$BASE_URL/api/orders/$ORDER_ID/cancel" -H "Authorization: Bearer $BUYER_TOKEN"
curl -fsS "$BASE_URL/api/items/item-1001" | jq .onSale
unset BUYER_PASSWORD BUYER_TOKEN
```

重复下单预期 409，取消订单后商品恢复可售。完成收货的商品维持售出状态，重复演示请选择待支付订单取消。

## 订单状态与库存

```mermaid
stateDiagram-v2
    [*] --> PENDING_PAYMENT: 锁库存并创建订单
    PENDING_PAYMENT --> PENDING_SHIPMENT: 模拟支付
    PENDING_SHIPMENT --> SHIPPED: 卖家发货
    SHIPPED --> COMPLETED: 买家确认收货
    PENDING_PAYMENT --> CANCELLED: 取消并释放库存
```

商品服务的 `item_reservations` 记录商品和订单 ID，通过事务维护预留记录与商品可售状态。订单服务使用条件更新限制状态流转。跨服务调用失败时尝试补偿，取消后的库存释放失败可以重试取消。

评价请求包含 `orderId`、`rating`（1 至 5）、`comment`（非空且最多 500 字符）。评价人取自网关认证身份，被评价人由订单双方决定。未完成或重复评价返回 409，非参与者返回 403，订单服务异常返回 503。

注册请求：userId、password、role，仅允许 BUYER 或 SELLER。商品发布请求：title、price，卖家身份由 JWT 决定。已被订单预留的商品不可手工重新上架。买入、卖出订单列表均由 JWT 确定用户，最多返回最近 100 条。评价统计返回 reviewCount 和 averageRating，无评价时平均分为 null。

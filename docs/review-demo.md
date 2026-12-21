# 评价服务验收

四个业务服务分别管理用户、商品、订单、评价；API 网关统一访问。Nacos 注册发现提供服务名解析，评价服务通过 OpenFeign 调用订单服务，不跨库查询。

```mermaid
flowchart LR
    Client --> Gateway
    Gateway --> User[user-service]
    Gateway --> Item[item-service]
    Gateway --> Order[order-service]
    Gateway --> Review[review-service]
    Order -->|OpenFeign| Item
    Review -->|OpenFeign| Order
    Order --> RabbitMQ
    User --> UDB[(user-db)]
    Item --> IDB[(item-db)]
    Order --> ODB[(order-db)]
    Review --> RDB[(review-db)]
    Nacos -.-> Gateway
    Nacos -.-> User
    Nacos -.-> Item
    Nacos -.-> Order
    Nacos -.-> Review
```

## 部署与演示

WSL Ubuntu 仓库根目录执行：

```bash
docker compose config --quiet
docker compose build review-service gateway-service
docker compose up -d review-service gateway-service
docker compose ps
docker compose exec -T nacos curl -fsS http://review-service:8084/actuator/health
```

在 Nacos 控制台展开 review-service，确认注册实例。完成订单支付、发货、收货后，使用买家或卖家 Token：

```bash
curl -i -X POST http://localhost:8080/api/reviews \
  -H "Authorization: Bearer $BUYER_TOKEN" \
  -H 'Content-Type: application/json' \
  -d "$(jq -cn --arg id "$ORDER_ID" '{orderId:$id,rating:5,comment:"交易满意"}')"
curl -i http://localhost:8080/api/reviews/users/seller-1001
bash scripts/review-test.sh
```

测试脚本注册隔离测试账号、经网关发布独立随机商品并搜索、上下架，然后登录、下单、查询订单列表、支付、发货、收货、评价及评分统计，验证 HTTP 状态码及评价身份，并在退出时清理本次测试数据。不会占用正式演示商品。

## 关键实现

- ReviewController 接收评分、内容、订单 ID，评价人由网关可信身份头确定。
- OrderClient 使用服务名调用订单详情，并传递评价人身份。连接超时 1 秒，读取超时 2 秒。
- ReviewService 判断订单参与者及 COMPLETED 状态，被评价人由买卖双方确定。
- reviews 表使用 order_id 与 reviewer_id 联合唯一键防并发重复评价，reviewee_id 索引支持查询。
- GET /api/reviews/users/{userId} 返回最近至多 100 条评价。

## 实际验证

评价与网关镜像构建成功，两个服务健康检查 UP。脚本通过未登录 401、未完成订单 409、非订单参与者 403、买卖双方互评 201、重复评价 409、公开评价查询 200。支付是模拟状态变更。信用分联动尚未实现。

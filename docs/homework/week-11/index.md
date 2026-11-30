# 第十一周 · 异步消息

## 设计领域事件

订单服务在创建订单并落库后发布 `OrderCreated`，用户服务订阅专用队列并异步记录通知处理结果。事件契约、消息 JSON 示例和可靠性边界见[订单创建领域事件](../../messaging.md)。

使用现有课程 Compose 环境，在仓库根目录运行。

```bash
docker compose up -d --build user-service order-service
bash scripts/message-test.sh
```

脚本依赖 Docker Compose、Bash 和 Python 3，通过 Compose 内部网络请求订单接口。每次执行创建一笔课程演示订单，成功时输出 HTTP 201 以及同一订单对应的发布确认和消费日志。任一日志超时都会退出并返回失败。

### 验证结果

本地 Compose 实测返回 HTTP 201，订单服务记录了 RabbitMQ 发布确认，用户服务随后记录了消费成功。两条日志的 eventId 和 orderId 均为 6965019e-d30a-4598-8c77-50cc6dfe85d1。

## 集成 RabbitMQ

根目录 `compose.yaml` 使用 `rabbitmq:4.3.6-management`。订单服务和用户服务在 RabbitMQ 健康检查通过后启动，并通过 Compose 内网连接 Broker。本机管理界面默认使用 15673 端口。4.3 实例使用独立的 `rabbitmq-43-data` 卷，原 4.4 数据卷予以保留。

订单落库后，生产者向 `secondlight.orders` 发布 `OrderCreated`，等待 Broker 确认并检查未路由返回。用户服务监听 `secondlight.user.order-created.notifications`，校验事件后记录消费结果。发布失败、超时或未路由时记录订单 ID 和错误信息，订单仍保留在数据库中。消费处理异常由监听容器记录并拒绝重新入队。

在仓库根目录运行以下命令。

```bash
docker compose up -d --build user-service order-service
docker compose exec -T rabbitmq rabbitmq-diagnostics -q server_version
bash scripts/message-test.sh
```

脚本先等待队列出现活跃消费者，再创建演示订单。只有找到同一订单的发布确认和消费日志才返回成功。

### 验证结果

- `rabbitmq-diagnostics -q server_version` 返回 `4.3.6`。正常验证返回 HTTP 201，并找到订单 `2bd0ddfd-e8d4-465d-a4e8-95a7e704c6f4` 对应的发布确认和消费日志。
- 停止本地 RabbitMQ 后创建演示订单，接口仍返回 HTTP 201，订单服务对订单 `3f75afde-f295-44c7-a7f8-5b7863f578d5` 记录发布失败 WARN。恢复 RabbitMQ 后，重跑脚本，新订单 `cae3bf91-b35a-4d64-98c1-008b9fb5907f` 再次完成发送和消费。

![RabbitMQ 4.3.6 与订单发布消费日志](screenshots/01-rabbitmq-version-and-message-flow.png)

![RabbitMQ 停止时的订单发布失败日志](screenshots/02-rabbitmq-publish-failure.png)

## 可观察证据

订单接口返回 HTTP 201 后，可通过同一订单 ID 核对生产者的发布确认和消费者的处理日志，再检查 RabbitMQ 队列的消费者数量和积压情况。本节的异步业务结果是用户服务记录通知处理日志。

在仓库根目录运行以下命令。

```bash
bash scripts/message-test.sh
docker compose exec -T rabbitmq rabbitmqctl -q list_queues \
  name consumers messages_ready messages_unacknowledged
docker compose exec -T rabbitmq rabbitmqctl -q list_bindings \
  source_name destination_name routing_key
```

- **队列状态**。Queue `secondlight.user.order-created.notifications` 通过 `order.created.v1` 绑定至 Exchange `secondlight.orders`。验证结束后有 1 个消费者，待消费和未确认消息均为 0。
- **服务日志与异步结果**。订单 `ff9d792c-34c1-42c8-aab9-c514796c4f35` 创建返回 HTTP 201，订单服务记录 `OrderCreated published`，用户服务记录 `OrderCreated consumed`，两条日志的 `eventId` 和 `orderId` 一致。消费成功日志表示通知处理流程已运行到记录结果的步骤。

[查看订单创建、发布和消费日志截图](screenshots/01-rabbitmq-version-and-message-flow.png)。

![RabbitMQ 通知队列详情，1 个消费者，Ready 与 Unacked 均为 0](screenshots/03-rabbitmq-notification-queue.png)

## 测试

`scripts/message-test.sh` 验证从创建订单到消费事件的完整流程。脚本先等待订单服务和通知队列的消费者就绪，再提交订单请求。只有接口返回 HTTP 201、生产者确认发布、消费者成功处理，且两条日志与本次订单 ID 一致时，脚本才返回成功。订单创建失败或等待日志超时会返回非零退出码。

在仓库根目录运行以下命令。

```bash
docker compose up -d --build user-service order-service
bash scripts/message-test.sh
```

正常用例实测订单 `e5fb6379-176f-4606-a41f-90e29171267e` 返回 HTTP 201，两条日志均包含该订单 ID，脚本退出码为 0。旧入口 `bash scripts/messaging-test.sh` 调用同一测试并通过。

失败用例传入不存在的商品，实测收到 HTTP 409，脚本退出码为 1。

```bash
bash scripts/message-test.sh week11-missing-item
echo "$?"
```

# 第十一周 · 异步消息

## 设计领域事件

订单服务在创建订单并落库后发布 `OrderCreated`，用户服务订阅专用队列并异步记录通知处理结果。事件契约、消息 JSON 示例和可靠性边界见[订单创建领域事件](../../messaging.md)。

使用现有课程 Compose 环境，在仓库根目录运行。

```bash
docker compose up -d --build user-service order-service
bash scripts/messaging-test.sh
```

脚本依赖 Docker Compose、Bash 和 Python 3，通过 Compose 内部网络请求订单接口。每次执行创建一笔课程演示订单，成功时输出 HTTP 201 以及同一订单对应的发布确认和消费日志。任一日志超时都会退出并返回失败。

### 验证结果

本地 Compose 实测返回 HTTP 201，订单服务记录了 RabbitMQ 发布确认，用户服务随后记录了消费成功。两条日志的 eventId 和 orderId 均为 6965019e-d30a-4598-8c77-50cc6dfe85d1。

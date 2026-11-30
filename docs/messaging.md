# 订单创建领域事件

SecondLight 的订单服务在订单写入 MySQL 后发布 `OrderCreated`。用户服务订阅事件并记录站内通知处理日志。通知处理独立于创建订单请求，可在用户服务恢复后继续消费积压消息。本节以日志作为通知处理结果。

| 项目 | 约定 |
| --- | --- |
| 事件 | `OrderCreated`，消息版本 1 |
| 生产者 | `order-service` |
| 消费者 | `user-service` |
| Exchange | `secondlight.orders`，持久化 Topic Exchange |
| Queue | `secondlight.user.order-created.notifications`，持久化业务队列 |
| Routing Key | `order.created.v1` |
| 消息格式 | UTF-8 JSON，`application/json` |

```json
{
  "eventId": "352f2009-d504-4688-ae99-dff454260b6c",
  "eventType": "OrderCreated",
  "schemaVersion": 1,
  "occurredAt": "2026-11-30T06:30:00Z",
  "orderId": "352f2009-d504-4688-ae99-dff454260b6c",
  "buyerId": "week11-messaging-demo"
}
```

每笔订单只产生一次创建事件，因此用订单 ID 作为事件 ID。发生时间使用 UTC ISO 8601 格式。消息仅携带通知处理所需的订单和买家标识。

生产者检查 RabbitMQ 发布确认及未路由返回。发送失败记录订单 ID，已落库的订单仍可查询。消费者校验事件名称、版本和必要标识，成功返回后由容器确认，处理异常由容器记录并拒绝重新入队。当前实现没有事务发件箱、发布补偿或死信队列，数据库写入与消息发布之间仍可能丢失事件。重复投递可能产生重复日志。

Compose 使用 RabbitMQ 4.4.1，管理界面默认监听本机 15673。课程本地默认账户可通过 `RABBITMQ_USER` 和 `RABBITMQ_PASSWORD` 覆盖。

运行及验证方式见[第十一周作业](homework/week-11/index.md)。

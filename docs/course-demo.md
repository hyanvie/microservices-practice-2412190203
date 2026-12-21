# 拾光集课程验收手册

计划 12 月 21 日汇报，最迟 12 月 28 日。现场先演示配置中心及以前的基础内容，再演示扩容和异步消息。

## 当前系统

本机通过 Docker Compose 启动。对外入口是网关，业务服务有用户、商品、订单、评价四个。评价服务独立注册、独立数据库，通过 OpenFeign 查询订单。Nacos、RabbitMQ 和 MySQL 是基础设施。扩容启动的是同一个订单服务的第二个实例，答辩时按服务职责和实例数量分别说明。

买家经网关登录并下单。网关把订单请求交给发现到的订单实例，订单服务通过 OpenFeign 按服务名查询和锁定商品，再向订单库写入待支付订单。同一服务的两个订单实例使用同一个订单库，所以能查询同一笔订单。完整命令见[微服务接口文档](api.md)。演示结束后取消待支付订单，以释放演示商品库存。

## 基础分演示

1. 在 WSL Ubuntu 的仓库根目录执行以下命令。已有本机 `.env` 时直接复用，首次部署按 [README 的 Nacos 初始化流程](../README.md#第七周-nacos-服务注册)准备本机配置。

   ```bash
   docker compose config --quiet
   docker compose up -d
   docker compose ps
   ```

2. 打开 Nacos 控制台（默认 `http://localhost:18081`），在服务管理中展开业务服务和网关，指给老师看服务名、实例 IP 和端口。说明服务名用于发现，容器 IP 会随实例变化。对应[第七周注册与发现](homework/week-07/index.md)。
3. 在 API 客户端经网关（默认 `http://localhost:8080`）发起 `POST /api/users/login`，用本机课程买家账号获取 `accessToken`。用 Bearer Token 查询 `GET /api/items/item-1001`，发送 `POST /api/orders`，请求体含 `itemId` 和 `buyerId`。展示 201 和 `PENDING_PAYMENT`，用返回的订单 ID 请求 `GET /api/orders/{orderId}`，再去掉 Token 请求同一 URL，预期 401。参照[第八周通信](homework/week-08/index.md)和[第九周网关与认证](homework/week-09/index.md)。
4. 在单实例基线上验证配置中心。用 [Nacos 配置清单](configuration.md)确认命名空间、Data ID 和 Group，先记录商品与订单的当前日志级别及容器启动时间，再只改商品的日志级别。用 `bash scripts/config-test.sh <商品预期级别> <订单预期级别>` 核对两个服务，并对比启动时间。恢复原值后再验证一次。选日志级别是因为它可直接读取，并且演示期间无需改数据库。对应[第十周配置管理](homework/week-10/index.md)。

## 评价服务演示

通过网关完成交易后，买卖双方可互评。演示命令、状态码及代码定位见 [评价服务验收](review-demo.md)。

## 加分项演示

- 订单扩容使用 `bash scripts/scaling-test.sh`。它先建立单实例基线，创建演示订单，然后通过 `docker compose up -d --scale order-service=2 gateway-service` 启动第二个订单实例。现场展示 Nacos 中的两个实例，并用两份容器访问日志证明同一订单经网关被两个实例成功读取。接着停原实例，验证剩余实例仍可读旧订单和创建新订单。脚本最后恢复并缩回单实例。详见[第十二周扩容](homework/week-12/index.md)。
- 有余量时再展示 RabbitMQ 的下单事件及消费验证，按[第十一周异步消息](homework/week-11/index.md)操作。
- 交易专项测试使用 `bash scripts/trade-test.sh`，检查 JWT 身份、库存冲突、订单越权、非法状态和重复取消；成功后释放本次测试占用的商品。
- 网关限流使用 `bash scripts/rate-limit-test.sh`，并发发起 40 次商品查询，观察 HTTP 200 和 429，再等待两秒确认恢复。固定窗口限流默认每秒允许 10 次查询，可通过 `ITEM_RATE_LIMIT` 调整；计数范围为单个网关实例。

  现场直接展示命令：

  ```bash
  seq 1 40 | xargs -P 40 -I '{}' curl -s -o /dev/null -w '%{http_code}\n' http://localhost:8080/api/items/item-1001 | sort | uniq -c
  curl -i http://localhost:8080/api/items/item-1001
  ```

## 订单状态演示

通过网关登录后使用买家 Token 创建订单并记录订单 ID。以下接口均通过网关调用，发货时需切换为该商品卖家的 Token。

| 方法与路径 | 使用角色 | 预期状态 |
| --- | --- | --- |
| `POST /api/orders/{id}/pay` | 买家 | `PENDING_SHIPMENT` |
| `POST /api/orders/{id}/ship` | 卖家 | `SHIPPED` |
| `POST /api/orders/{id}/receive` | 买家 | `COMPLETED` |
| `POST /api/orders/{id}/cancel` | 买家 | `CANCELLED`（仅待支付订单） |

例如 `curl -i -X POST "$BASE_URL/api/orders/$ORDER_ID/pay" -H "Authorization: Bearer $BUYER_TOKEN"`。
越权操作返回 403，非法状态流转返回 409。订单服务通过带原状态条件的 SQL 更新防止并发覆盖。
支付是模拟状态变更。创建订单通过 Feign 锁定商品库存，取消订单按订单 ID 释放库存；同一商品的重复订单会返回 409。取消后若释放请求失败，可重试取消。跨服务异常补偿仍存在进程中断窗口。

## 代码定位

| 老师可能追问 | 打开位置 |
| --- | --- |
| 下单 POST 是哪一行 | [OrderController.java](../services/order-service/src/main/java/com/zjgsu/hyh/controller/OrderController.java#L24) 的 `@PostMapping` 绑定请求，创建订单逻辑在 [OrderService.java](../services/order-service/src/main/java/com/zjgsu/hyh/service/OrderService.java#L41)，写入 SQL 在同文件第 61 行 |
| 订单端怎么找到商品端 | [ItemClient.java](../services/order-service/src/main/java/com/zjgsu/hyh/client/ItemClient.java#L7) 的 `@FeignClient(name = "item-service")`，业务调用在 OrderService 第 101 行 |
| 网关如何选择订单实例 | [compose.yaml](../compose.yaml#L208) 设置 `lb://order-service`，网关的 [application.yml](../services/gateway-service/src/main/resources/application.yml#L25) 定义订单路由 |
| 配置怎么刷新 | 商品和订单各自的 `src/main/resources/application.yml` 第 5 行通过 `spring.config.import` 导入 Nacos 配置并启用 `refreshEnabled` |

## 排练问题与证据

- 最新本地联调：商品、订单和网关镜像重建成功，网关健康检查返回 `UP`。`bash scripts/trade-test.sh` 四组断言通过，包括 JWT 身份绑定、库存冲突、越权与非法状态、取消及库存恢复。商品服务 Maven 测试 2 项、订单服务 Maven 测试 7 项均通过；网关编译通过。模拟支付到完成收货已通过订单服务单元测试。
- 网关限流实测：40 次并发请求中 10 次返回 200，30 次返回 429，两秒后商品查询恢复。网关镜像已重建并启动。

- 容器启动后，应用健康和服务发现可用的时间可能不同。先看 `docker compose ps`，再看 Nacos 实例和网关请求。扩容脚本以两个容器都记录成功查询作为生效证据。
- 现有冒烟脚本退出时会执行 `docker compose down`，基础演示期间用上面的网关操作核验，避免中途关闭整套环境。
- 报告按每项写清实现文件、操作命令、预期和实际结果。配置热更新保留前后日志级别与容器启动时间，扩容保留实例数、两个成功访问日志和停实例后的查询结果。

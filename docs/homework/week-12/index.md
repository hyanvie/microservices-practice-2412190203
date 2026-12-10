# 第十二周 应用扩容与验证

## 一、扩容方案

选择 SecondLight 的订单服务 `order-service`。该服务负责创建和查询订单，订单持久化在 MySQL 容器 `order-db` 的 `secondlight_order` 数据库中，容器数据目录使用 `order-db-data` 卷。

所有业务读写均通过 Gateway 进行，本机默认入口为 `http://127.0.0.1:8080`。登录后携带 Bearer Token，调用 `POST /api/orders`，传入 `itemId` 和 `buyerId` 创建订单。再调用 `GET /api/orders/{orderId}` 查询订单。后续跨实例读取、停实例和缩容验证均使用本次新建订单返回的同一 ID，并核对商品 ID 和买家 ID。停掉原实例后的写入另建一笔订单，以验证剩余实例仍有写入能力。

| 组件 | 部署关系 |
| --- | --- |
| Gateway | 接收订单请求。双实例阶段计划将现有直连 URI 改为 `lb://order-service`，通过 Nacos 发现和 Spring Cloud LoadBalancer 选择实例。 |
| Nacos | 两个订单实例以同一服务名 `order-service` 注册，各自使用容器网络地址和内部端口 `8082`。 |
| 订单实例 A、B | 使用同一镜像及业务配置，分别运行在独立容器中，连接同一个 `order-db:3306/secondlight_order`。 |
| MySQL | 保持一套订单数据库和持久卷，两个应用实例共享订单记录。 |

| 阶段 | 订单服务实例数 | 部署方式 |
| --- | --- | --- |
| 单实例基线 | 1 | 启动现有 Compose 应用，保留一个订单实例，通过 Gateway 创建并查询实验订单。 |
| 扩容 | 2 | 后续在现有 `compose.yaml` 中移除订单服务固定的 `container_name`，配置 Gateway 的订单发现路由和负载均衡支持，再用 `docker compose up -d --scale order-service=2` 启动两个实例。等待 Nacos 显示两个健康实例及网关刷新后，通过实例日志或实例标识核对请求落点。 |
| 恢复单实例 | 1 | 先在双实例阶段单独停止原实例，等待网关发现刷新后检查剩余实例的读写。随后用 `docker compose up -d --scale order-service=1` 将部署目标恢复为一个实例，确认保留实例就绪，并通过 Gateway 查询同一实验订单。 |

两个实例共享订单库，才能让任意健康实例读取另一实例已经提交的订单，并在停止容器或缩容后继续访问同一记录。每个进程有自己的数据库连接池。如果单实例连接池上限为 N，两个同配置实例的池上限合计可达 2N。实际连接数还取决于连接池配置和请求负载，扩容时需要核对 MySQL 的可用连接额度。

本节记录部署方案。双实例配置、注册状态和业务读写将在后续小节实施和验证。

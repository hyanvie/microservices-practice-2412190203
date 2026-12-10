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

双实例配置和启动检查见第二节。停止实例与缩容后的业务验证将在后续小节记录。


## 二、多实例配置

| 文件 | 关键配置 |
| --- | --- |
| `compose.yaml` | 移除 `order-service` 的固定 `container_name`，由 Compose 为副本分配不同容器名。两个副本都监听各自容器内的 `8082`，无宿主机端口映射。 |
| `compose.yaml` | 网关的 `ORDER_SERVICE_URI` 设为 `lb://order-service`。订单服务沿用已有 Nacos 注册配置，两个副本共享服务名和分组，以各自容器 IP 区分。 |
| `compose.yaml` | 两个订单实例沿用同一个 `DB_URL`，连接 `order-db:3306/secondlight_order`。订单通过 JDBC 写入和查询 MySQL 的 `orders` 表。 |
| `services/gateway-service/pom.xml` | 添加 `spring-cloud-starter-loadbalancer`，使网关的订单路由从 Nacos 获取实例列表并选择目标。 |

在仓库根目录执行：

```bash
docker compose config --quiet
docker compose up -d --build --scale order-service=2
docker compose ps order-service gateway-service
```

启动后等待两个订单实例完成注册。打开 Nacos 控制台的「服务管理 → 服务列表 → order-service → 详情」，核对两个实例均健康、已启用，且 IP 不同。

### 启动与验证结果

Compose 配置检查通过，网关镜像重新构建成功。启动命令返回时两个订单容器刚进入运行状态，随后等待约 45 秒再检查应用和注册状态。Nacos 实例查询与容器 IP 核对结果如下。

| Compose 实例 | 注册地址 | Nacos 状态 | 应用健康 |
| --- | --- | --- | --- |
| `order-service-1` | `172.18.0.2:8082` | 健康、已启用 | `UP` |
| `order-service-2` | `172.18.0.9:8082` | 健康、已启用 | `UP` |

通过 Gateway 创建订单返回 HTTP 201，查询同一订单返回 HTTP 200。实验订单 ID 为 `8aa8d0b2-3252-4033-a54a-69c5168318eb`，商品为 `item-1001`，买家为 `buyer-1001`，状态为 `PENDING_PAYMENT`。通过 Compose 内网分别按两个注册 IP 查询该订单，实例返回的 ID、商品、买家及状态均一致。这验证了共享订单数据，后续可以沿用同一 ID 验证停实例和缩容。

### 截图

截图保存到 `docs/homework/week-12/screenshots/`。

| 文件名 | 截图内容 |
| --- | --- |
| `01-scaling-config.png` | 扩容配置差异，展示移除固定容器名、订单路由和网关负载均衡依赖。 |
| `02-compose-two-instances.png` | `docker compose ps order-service gateway-service` 输出，展示两个订单容器与网关的运行状态。 |
| `03-nacos-order-instances.png` | Nacos 的 `order-service` 实例详情，展示两个实例的地址、端口和健康状态。 |

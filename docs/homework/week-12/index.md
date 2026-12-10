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


## 三、扩容验证

在仓库根目录使用 WSL Ubuntu 运行。脚本使用 Compose 中网关映射的端口和现有买家测试账号，也可通过 `BASE_URL`、`BUYER_ID`、`BUYER_PASSWORD` 和 `ITEM_ID` 指定本地实验参数。需要 Docker Compose、`curl`、`jq`。运行结束后，订单服务保持单实例，MySQL 卷和历史订单保留。

```bash
bash -n scripts/scaling-test.sh
docker compose config --quiet
(set -o pipefail; bash scripts/scaling-test.sh 2>&1 | tee /tmp/secondlight-scaling-test.log)
```

脚本按以下顺序执行，登录、创建订单、查询都通过同一个 Gateway 地址。

1. 执行 `docker compose up -d --scale order-service=1 gateway-service`，等待单实例健康，保存原容器 ID。为订单买家字段加上本轮实验标识，核对创建返回 HTTP 201 和查询返回的四个关键字段。
2. 执行 `docker compose up -d --scale order-service=2 gateway-service`，等待双实例健康，通过网关重复查询原订单。脚本核对原容器在扩容后的成功读取次数高于基线，且新增容器也产生同一订单的成功读取日志。
3. 用 `docker stop <原容器 ID>` 停止原容器，等待剩余实例接手。通过网关连续三次读回原订单后，新建另一条带实验标识的订单并查询核对。
4. 用 `docker start <原容器 ID>` 恢复原容器，等两个实例就绪后，用 `docker compose up -d --scale order-service=1 gateway-service` 缩容。通过网关核对两条记录的 ID、商品、买家和状态。

脚本通过 `ORDER_ACCESS_LOG_ENABLED=true` 为本次实验启用订单服务的 Tomcat 访问日志。每个容器各自写入 `/tmp/secondlight-order-access/access.log`，只记录 HTTP 方法、路径与状态码。脚本按容器 ID 读取 `GET /api/orders/<订单 ID> 200`，结合实验唯一 ID 识别实际处理请求的实例。每轮检查最多 30 次，重试间隔为 2 秒。HTTP 请求有超时，创建失败时立即退出，以免重复写入。

### 实际验证结果

实验标识为 `week12-20261210T012156-9a406de0`，网关入口为 `http://127.0.0.1:8080`。脚本退出码为 0。

| 订单 | ID | 商品 | 买家字段 | 状态 |
| --- | --- | --- | --- | --- |
| 单实例基线 | `cac1c0da-b00c-46b5-a69b-8d0b806d715b` | `item-1001` | `week12-20261210T012156-9a406de0-baseline` | `PENDING_PAYMENT` |
| 停止原实例后创建 | `bc7827e8-9bfb-44f4-9109-a5963f475661` | `item-1001` | `week12-20261210T012156-9a406de0-survivor` | `PENDING_PAYMENT` |

| 阶段 | 实测结果 |
| --- | --- |
| 单实例基线 | 原容器第 4 次健康检查通过。创建原订单返回 HTTP 201，随即读取返回 HTTP 200。 |
| 双实例运行 | 双实例第 3 次健康检查通过。到第 13 次网关查询时，两个容器都记录了原订单的成功读取，且原容器的命中次数超过基线。 |
| 停止原实例 | 第 10 次检查时累计连续三次读回原订单。通过网关新建第二笔订单返回 HTTP 201，第一次查询即读回该订单，新增实例的访问日志记录了 HTTP 200。 |
| 恢复并缩容 | 第 4 次检查时原容器与新增容器均健康。缩容保留原容器，原订单在第 4 次检查读回，新订单在首次检查读回，两笔订单的关键字段均一致。 |

扩容后从两个实例提取的访问日志如下，每行以完整容器 ID 开头，第一行对应原容器。

```text
0f5fe8057393d64e92914c8e7c2825a066d401b6d1726347fe90e1a63cea0d42 GET /api/orders/cac1c0da-b00c-46b5-a69b-8d0b806d715b 200
3ca1b9ddfbaf63d5008b00144011afc0c30740cabe8a79d74f28d83fee76311c GET /api/orders/cac1c0da-b00c-46b5-a69b-8d0b806d715b 200
```

首次试跑在停止原实例后仅确认了一次读成功，紧随其后的写入超时。增加连续读取检查后，使用新的实验标识重新执行，四个阶段全部通过。

### 截图

在 `docs/homework/week-12/screenshots/` 保存以下两张验证截图。两条命令读取同一次执行的本地日志。

| 文件名 | 内容 |
| --- | --- |
| `04-scaling-baseline-and-dual-routing.png` | 基线订单、原容器与新增容器 ID、两条实际访问日志。 |
| `05-scaling-stop-and-scale-down.png` | 停止原实例后的读写、恢复和缩容后两个订单的读回，以及脚本最终通过结果。 |

```bash
sed -n '/^\[1\/4\]/,/^\[3\/4\]/{ /^\[3\/4\]/d; p; }' /tmp/secondlight-scaling-test.log |
  grep -E '^\[|^PASS|^原容器|^新增容器|^网关入口|^[0-9a-f]{64} GET'

sed -n '/^\[3\/4\]/,$p' /tmp/secondlight-scaling-test.log |
  grep -E '^\[|^PASS|^\$ docker|^剩余容器|^缩容保留'
```


## 四、复盘说明

- **新增实例读到了扩容前的数据。** 订单 `cac1c0da-b00c-46b5-a69b-8d0b806d715b` 在单实例阶段创建。扩容后反复通过 Gateway 查询，新增容器 `3ca1b9dd…` 的独立访问日志记录了同一订单的 `GET /api/orders/<订单 ID> 200`，脚本校验查询响应中的 ID、商品、买家和状态均与创建响应一致。原容器的成功读取次数也高于基线，说明两个实例都处理了扩容后的请求。参见 [基线和双实例转发截图](screenshots/04-scaling-baseline-and-dual-routing.png)。
- **停止一个应用实例后，剩余实例可以接手。** 前提是剩余实例已启动并能处理请求，在 Nacos 中健康注册，Gateway 已刷新实例列表且能访问它。两个实例共用 MySQL 订单库，原实例停止后，剩余实例仍能读取已提交的数据。创建订单还依赖商品服务和本次 Compose 配置中启用的 RabbitMQ 可用。实测中剩余实例读回了旧订单，也创建并读回了新订单。参见 [停实例和缩容截图](screenshots/05-scaling-stop-and-scale-down.png)。
- **应用扩容无法解决数据库瓶颈或故障。** 两个实例仍向同一个 MySQL 发起读写。若数据库已受限于 CPU、磁盘 I/O、锁竞争或连接数，新增实例各自的连接池还可能增加数据库压力。数据库不可用时，两个实例都会失去持久化读写能力。本次仅验证应用实例启停和数据保留，未测量吞吐上限或验证数据库故障切换。
- **实例停止后，网关发现存在刷新窗口。** 首次试跑停止原实例后，一次查询成功，紧随其后的写入仍超时。脚本随后改为连续三次读回同一订单才执行写入，并为检查设置重试上限。复测在第 10 次检查时达到连续三次读成功，新订单创建返回 HTTP 201，缩容后两笔订单都能读回。该结果验证了等待就绪后的可用性，切换期间仍可能出现超时。

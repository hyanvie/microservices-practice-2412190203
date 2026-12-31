# 拾光集 · 二手交易平台（SecondLight）

> 面向校园及周边社区的二手物品交易系统，《微服务开发与实践》课程持续演进项目。

拾光集从单体应用起步，逐步完成持久化、微服务拆分、注册发现、服务通信、网关认证、配置管理、异步消息和实例扩容。当前版本由**用户、商品、订单、评价四个业务服务和独立 API 网关**组成，通过 HTTP API 完成“注册登录 → 发布与搜索商品 → 下单 → 模拟支付 → 发货 → 收货 → 双方互评”的交易闭环。目前没有前端页面。

本 README 说明期末版本的实际功能与复现方法；每周作业保留开发过程与阶段性证据。入口：[接口文档](docs/api.md) · [课程验收手册](docs/course-demo.md) · [评价服务验收](docs/review-demo.md)。历史文档中的规划、旧接口与单体运行方式不作为当前微服务版的操作依据。

## 1. 业务背景与目标用户

校园及周边社区存在教材、电子产品、生活用品等闲置交易需求，但信息往往分散在班级群、朋友圈和公告栏，物品难检索；交易依赖私聊，履约状态与历史口碑也缺少统一记录。拾光集希望将商品信息、订单履约和交易评价纳入统一流程，降低沟通成本与信任成本。

| 角色 | 核心需求 | 当前支持 |
| --- | --- | --- |
| 买家 | 找到合适商品、完成购买、跟踪交易、参考评价 | 搜索、下单、模拟支付、收货、评价 |
| 卖家 | 发布闲置、管理可售状态、处理订单、积累评价 | 发布、上下架、卖出订单查询、发货、评价 |
| 管理员 | 内容审核、处理违规和纠纷 | 已有 ADMIN 演示身份与权限隔离，管理业务尚未实现 |

业务上同一个人可以既买又卖；当前账号模型为单一角色，公开注册只允许 BUYER 或 SELLER，演示使用不同角色账号。

## 2. 功能模块与完成边界

| 模块 | 当前实现 | 尚未实现的原始规划 |
| --- | --- | --- |
| 用户服务 | 注册登录、JWT 签发、角色与个人身份查询 | 实名认证、个人主页、信用分联动、违规用户处理 |
| 商品服务 | 标题与价格发布、属主上下架、详情、可售列表、标题关键词搜索、库存预留与释放 | 编辑、分类、图片管理、管理员审核、价格区间筛选 |
| 订单服务 | 买入/卖出列表、参与者查询、下单、模拟支付、发货、收货、待支付取消 | 真实支付、物流轨迹、超时自动取消、纠纷仲裁 |
| 评价服务 | 已完成订单双方各评一次、公开评价列表、评价数量与平均分 | 按商品查询、信用分联动 |
| 聊天服务 | 尚未开发 | 咨询、议价、消息记录与未读提醒、实时推送 |

商品以一件闲置物品为库存单位，通过可售状态和订单预留记录控制购买。发布后直接可售，不经过审核；商品、个人订单、评价列表最多返回 100 条，尚未实现完整分页。

### 核心交易流程

1. 卖家发布商品，买家浏览或按标题关键词搜索。
2. 买家携带 Token 下单；网关确定身份，订单服务通过 OpenFeign 查询并预留商品。
3. 订单写入订单库，进入待支付；发布 `OrderCreated` 事件，用户服务异步记录通知处理日志。
4. 买家模拟支付，卖家发货，买家确认收货，订单完成。
5. 双方互评；评价服务查询订单验证状态与参与者，保存评价并提供统计。
6. 待支付订单可取消并释放库存；完成收货的商品维持售出状态。

```mermaid
stateDiagram-v2
    [*] --> PENDING_PAYMENT: 预留库存并下单
    PENDING_PAYMENT --> PENDING_SHIPMENT: 买家模拟支付
    PENDING_PAYMENT --> CANCELLED: 买家取消并释放库存
    PENDING_SHIPMENT --> SHIPPED: 卖家发货
    SHIPPED --> COMPLETED: 买家收货
    COMPLETED --> [*]
    CANCELLED --> [*]
```

## 3. 系统架构与技术实现

```mermaid
flowchart LR
    Client[HTTP API 客户端] --> Gateway[gateway-service :8080]
    Gateway --> User[user-service :8083]
    Gateway --> Item[item-service :8081]
    Gateway --> Order[order-service :8082]
    Gateway --> Review[review-service :8084]
    Order -->|Feign 查询/预留/释放| Item
    Review -->|Feign 校验订单| Order
    Order -->|OrderCreated| MQ[RabbitMQ]
    MQ -->|异步消费| User
    User --> UDB[(secondlight_user)]
    Item --> IDB[(secondlight_item)]
    Order --> ODB[(secondlight_order)]
    Review --> RDB[(secondlight_review)]
    Nacos[Nacos 注册发现] -.-> Gateway
    Nacos -.-> User
    Nacos -.-> Item
    Nacos -.-> Order
    Nacos -.-> Review
    Config[Nacos 配置中心] -.->|日志级别热更新| Item
    Config -.-> Order
```

业务服务分别拥有独立 MySQL 数据库、账号和命名数据卷；跨服务只传业务 ID，通过 API 交互，不跨库读写。Controller 接收请求，Service 处理规则，JdbcTemplate 访问本服务数据。早期 `monolith/` 使用 Spring Data JPA，保留用于对照演进过程，不由当前根目录 Compose 启动。

| 组件 | 项目实际配置 | 锁定位置 |
| --- | --- | --- |
| Java | 25，容器使用 Eclipse Temurin 25 | 各服务 POM、Dockerfile |
| Spring Boot | 4.0.8 | 各服务 POM |
| Spring Cloud / Alibaba | 2025.1.0 / 2025.1.0.0，按服务需要引入 | 各服务 POM |
| Maven | 容器构建 3.9.11；共享 Wrapper 配置 3.10.0 | Dockerfile、`monolith/.mvn/wrapper/` |
| MySQL | 8.4.11 | `compose.yaml` |
| Nacos | 3.2.4，单机模式 | `compose.yaml` |
| RabbitMQ | 4.3.6-management | `compose.yaml` |
| 网关与认证 | Spring Cloud Gateway、Spring Security、JWT | 网关和用户服务 |

容器构建与 Wrapper 的 Maven 版本存在差异，优先按下文 Compose 方式复现。这里记录项目实际配置，不将其等同于生产环境支持认证。

### 主要设计决策与解决的问题

| 遇到的问题 | 当前方案与原因 | 限制 |
| --- | --- | --- |
| 单体商品、订单职责耦合 | 按业务拆服务、数据独立，保留单体作历史对照 | 增加部署及故障处理成本 |
| 容器地址变化、服务扩容 | Feign 按服务名发现下游，网关订单与评价路由使用 `lb://` | 用户、商品路由仍使用 Compose 固定服务名 HTTP 地址 |
| 伪造身份、操作他人订单 | 网关验签、角色校验并重建身份头，服务再校验商品与订单归属 | 内部服务信任身份头，必须保持内网隔离，不能直接暴露公网 |
| 同一商品重复购买 | 商品库条件更新与预留记录，释放时匹配商品和订单 ID | 未使用跨服务强一致事务 |
| 多实例并发推进订单 | SQL 同时匹配订单 ID 和原状态，检查更新行数 | 只保护本地订单状态 |
| 下单失败留下库存锁定 | 写单失败尝试补偿释放，已取消订单可重试取消以重试释放 | 进程中断仍可能留下补偿窗口 |
| 通知阻塞下单 | 订单落库后通过 RabbitMQ 异步通知 | 结果为日志；无事务发件箱、可靠发布补偿或死信队列，消息可能丢失或重复处理 |
| 重复、越权评价 | API 校验订单状态与参与者，数据库联合唯一键防重复 | 尚未联动信用分 |
| 配置变更与热点查询 | 商品/订单日志级别热更新，网关固定窗口限流 | 默认每秒 10 次商品查询，计数仅在单个网关实例内 |

代码入口：[订单服务](services/order-service/src/main/java/com/zjgsu/hyh/service/OrderService.java)、[商品服务](services/item-service/src/main/java/com/zjgsu/hyh/service/ItemService.java)、[评价服务](services/review-service/src/main/java/com/zjgsu/hyh/review/ReviewService.java)。协议与安全边界见 [消息约定](docs/messaging.md)、[安全说明](docs/security.md)。当前未接入 Seata、Sentinel 或完整监控平台。

## 4. 部署与运行

以下命令在 **Ubuntu / WSL Ubuntu Bash 的仓库根目录**执行。需要 Git、Docker Engine 或已启用 WSL 集成的 Docker Desktop、Docker Compose v2，以及 `curl`、`jq`、`openssl`。首次构建需联网获取镜像与依赖；容器构建不要求宿主机安装 Java/Maven。

### 4.1 准备本地配置

```bash
git clone git@github.com:hyanvie/microservices-practice-2412190203.git
cd microservices-practice-2412190203
docker info
docker compose version
test -f .env || cp .env.example .env
chmod 600 .env
openssl rand -base64 32   # NACOS_AUTH_TOKEN
openssl rand -hex 32      # JWT_SECRET
openssl rand -hex 32      # NACOS_AUTH_IDENTITY_KEY
openssl rand -hex 32      # NACOS_AUTH_IDENTITY_VALUE
```

编辑 `.env`，将以上四项分别填入随机值，设置 `NACOS_USERNAME=nacos`，为 `NACOS_PASSWORD` 设置本地管理员密码。不要保留占位值，不要提交 `.env` 或真实密钥。JWT 密钥由用户服务与网关共享。

模板中的 `MYSQL_*`、`DB_*`、`APP_PORT` 属于早期单体配置，修改它们不会改变当前微服务数据源；各微服务连接由 `compose.yaml` 分别设置。数据库和 RabbitMQ 默认密码仅用于本地课程演示，其他环境部署前需统一调整相关配置。

```bash
docker compose config --quiet
git check-ignore -v .env
```

### 第七周 Nacos 服务注册

保留此标题以兼容已有课程文档链接。以下为当前版本首次部署流程；已有数据卷并完成管理员初始化时，跳过初始化请求，确保 `.env` 密码与现有账号一致。

```bash
docker compose up -d nacos
docker compose ps nacos
# 等待 Nacos healthy；输入与 .env 中 NACOS_PASSWORD 相同的密码
read -rsp 'Nacos 管理员密码: ' NACOS_ADMIN_PASSWORD
printf '\n'
curl --fail-with-body -X POST http://localhost:18848/nacos/v3/auth/user/admin \
  -H 'Content-Type: application/x-www-form-urlencoded' \
  --data-urlencode "password=$NACOS_ADMIN_PASSWORD"
unset NACOS_ADMIN_PASSWORD
```

Nacos 3.2 首次没有默认管理员密码。打开 [Nacos 控制台](http://localhost:18081)，使用 `nacos` 与初始化密码登录。失败时查看 `docker compose logs --tail=100 nacos`，不要通过删除数据卷处理账号问题。

### 4.3 启动完整系统

```bash
docker compose up -d --build
docker compose ps
curl -fsS http://localhost:8080/actuator/health
curl -fsS http://localhost:8080/api/items/item-1001 | jq .
```

网关健康应返回 `UP`，商品接口应返回演示商品。服务首次启动执行各自建表与演示数据初始化 SQL；健康和注册就绪有时间差，暂时失败时先看日志与 Nacos 实例再重试。Nacos `DEFAULT_GROUP` 应显示四个业务服务和网关。

商品与订单的远程配置导入默认为 `optional:`，基础交易可不创建远程配置；热更新演示前，按 [配置清单](docs/configuration.md)创建 `dev` 命名空间、两个 YAML 配置及 `SECONDLIGHT` Group。发现分组和配置分组不是同一设置。

| 入口 | 默认地址或端口 | 用途 |
| --- | --- | --- |
| 网关 | `http://localhost:8080` | 所有外部业务 API |
| Nacos 控制台 | `http://localhost:18081` | 注册实例、配置管理 |
| Nacos 服务端 / SDK | `18848` / `19848` | 对应容器 `8848` / `9848` |
| RabbitMQ 管理台 | `http://localhost:15673` | 队列与消费情况 |
| 业务服务、MySQL | 仅 Compose 内网 | 不向宿主机直接暴露 |

端口冲突时调整 `GATEWAY_PORT`、`NACOS_*_PORT` 或 `RABBITMQ_MANAGEMENT_PORT`；改变端口后同步修改初始化命令、访问地址及支持 `BASE_URL` 的脚本参数。

### 4.4 日常管理

```bash
docker compose logs --tail=100 gateway-service order-service item-service
docker compose stop       # 停止，保留容器与数据
docker compose up -d      # 再次启动
docker compose down      # 移除容器和网络，保留命名数据卷
```

订单和商品状态会持久保存。重复演示时选新商品，或取消待支付订单释放库存，不要删除数据卷。Dockerfile 构建跳过测试，镜像构建成功不能代替测试通过。

## 5. 验证与期末演示

### 演示账号

| 用户 ID | 密码 | 角色 |
| --- | --- | --- |
| buyer-1001 | BuyerDemo!2026 | BUYER |
| seller-1001 | SellerDemo!2026 | SELLER |
| seller-1002 | SellerDemo!2026 | SELLER |
| admin-1001 | AdminDemo!2026 | ADMIN |

以上是课程初始化演示账号。`POST /api/users/login` 接收 `userId`、`password`，返回 `accessToken`；受保护接口携带 `Authorization: Bearer <token>`。创建订单只需 `itemId`，买家身份取自 JWT。

### 最小验证流程

完成部署后，在根目录逐个执行：

```bash
curl -fsS http://localhost:8080/actuator/health
bash scripts/auth-test.sh
bash scripts/review-test.sh
```

认证脚本检查登录与认证授权。评价脚本覆盖注册、重复注册、禁止注册管理员、发布随机商品、搜索、属主上下架、下单、订单列表、支付、发货、收货、双方评价与评分统计，还验证未登录、越权、未完成订单评价、重复评价。退出时清理本次测试数据，不占用固定演示商品；需本地 Compose 数据库可访问。修改密码后可通过 `BUYER_PASSWORD`、`SELLER_PASSWORD` 覆盖脚本默认值。

手动 curl 请求见 [接口文档](docs/api.md)。正常下单与评价应返回 201，未认证 401，角色或归属不符 403，库存冲突、非法状态或重复评价 409，下游不可用 503，触发限流 429。

| 专项 | 命令 | 观察重点与影响 |
| --- | --- | --- |
| 交易库存 | `bash scripts/trade-test.sh` | 身份绑定、库存冲突、越权、状态及重复取消；需演示商品可售 |
| 配置热更新 | `bash scripts/config-test.sh WARN WARN` | 先按清单配置级别，验证商品与订单独立配置；实参随预期级别调整 |
| 异步消息 | `bash scripts/messaging-test.sh` | 发布、积压与恢复消费；会操作消费者，演示前阅读脚本 |
| 网关限流 | `bash scripts/rate-limit-test.sh` | 并发查询出现 200/429，等待后恢复 |
| 订单扩容 | `bash scripts/scaling-test.sh` | 两实例访问日志、共享订单库、停一个实例后仍可读写；最后缩回单实例 |

`scripts/smoke-test.sh`、`scripts/e2e-test.sh` 会启停服务并在退出时执行 `docker compose down`，不要在现场主流程中途运行。专项脚本应逐个执行，避免故障、扩容与交易测试互相影响。

### 自动化测试

宿主机安装 JDK 25，并确认共享 Wrapper 配置的 Maven 发行包可下载后，可执行：

```bash
set -e
for service in user-service item-service order-service review-service gateway-service; do
  ./monolith/mvnw -B -f "services/$service/pom.xml" test
done
# 早期单体的独立测试
./monolith/mvnw -B -f monolith/pom.xml test
```

以各模块实际输出为准，无用例的模块不算已覆盖。模拟依赖或内存数据库测试不能证明 MySQL、Nacos、RabbitMQ 集成，仍需运行 Compose 下的验证。

### 实际证据与验证边界

[课程验收手册](docs/course-demo.md)记录了交易专项通过，以及 40 次并发查询中 10 次 200、30 次 429、等待后恢复的本地结果；[评价服务验收](docs/review-demo.md)记录了双方互评、重复评价和越权验证；[第十二周作业](docs/homework/week-12/index.md)保存了扩容记录与截图。这些属于对应开发阶段的证据，不能替代当前检出版本的重新验证。

验收时应记录当前版本、执行命令、实际响应和未覆盖项，分别说明单元测试、镜像构建、容器联调与故障验证结果。项目交付范围为本地课程环境，未进行生产部署或客户验收。

## 6. 仓库结构与开发过程

```text
.
├── compose.yaml            # 当前微服务与基础设施编排
├── .env.example            # 本地配置模板
├── services/
│   ├── user-service/       # 用户、认证、事件消费
│   ├── item-service/       # 商品与库存
│   ├── order-service/      # 订单履约、Feign、事件发布
│   ├── review-service/     # 互评与统计
│   └── gateway-service/    # 统一入口、认证授权、限流
├── monolith/               # 早期单体与共享 Maven Wrapper
├── scripts/                # 联调与专项验证脚本
└── docs/                   # 接口、设计、验收及每周作业证据
```

开发沿着“先跑通单体交易，再拆分服务和数据，再完善治理及业务闭环”推进。单体与每周文档保留阶段性设计，当前完成边界以本 README 与源码为准。

| 阶段 | 作业记录 |
| --- | --- |
| 第 1～3 周 | [环境与仓库](docs/homework/week-01/index.md)、[选题规划](docs/homework/week-02/index.md)、[项目提案](docs/homework/week-03/index.md) |
| 第 4～6 周 | [单体持久化](docs/homework/week-04/index.md)、[容器化](docs/homework/week-05/index.md)、[服务拆分](docs/homework/week-06/index.md) |
| 第 7～9 周 | [注册发现](docs/homework/week-07/index.md)、[服务通信](docs/homework/week-08/index.md)、[网关与认证](docs/homework/week-09/index.md) |
| 第 10～12 周 | [配置管理](docs/homework/week-10/index.md)、[异步消息](docs/homework/week-11/index.md)、[实例扩容](docs/homework/week-12/index.md) |
| 期末完善 | [微服务接口](docs/api.md)、[评价服务验收](docs/review-demo.md)、[演示顺序与代码定位](docs/course-demo.md) |

## 7. 后续演进方向

优先完善库存补偿、事务发件箱、消息幂等与死信处理，缩小跨服务故障窗口；随后完善分页、数据库版本化迁移、自动化门禁和监控。业务上保留聊天议价、实名认证、商品审核与信用分联动方向，根据实际需求逐步落地。真实支付、物流对接与生产高可用不属于本次课程验收范围。

## 课程信息

- 课程：微服务开发与实践
- 姓名：何衍慧
- 学号：2412190203
- 仓库用途：记录同一项目从需求分析、单体实现到服务拆分、测试与部署的全过程，保留历史提交以便追溯。

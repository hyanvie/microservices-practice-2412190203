# 拾光集 · 二手交易平台（SecondLight）

当前微服务版本包含用户、商品、订单、评价四个业务服务，另有独立 API 网关。评价服务通过 Nacos 和 OpenFeign 查询订单，由独立 MySQL 库保存双方评价。启动及验证见 [评价服务验收](docs/review-demo.md)。

12 月 21 日课程验收的本机启动、演示顺序和代码定位见[课程验收手册](docs/course-demo.md)。

当前微服务接口、订单状态和直接调用命令见[微服务接口文档](docs/api.md)。

> 面向校园及周边社区的二手物品交易微服务系统，是《微服务开发与实践》课程本学期持续演进的唯一项目。

## 项目简介

拾光集是一个二手交易平台，帮助用户便捷、安全地完成闲置物品的发布、浏览、议价、下单与交易评价。系统覆盖"发布商品 → 买卖沟通 → 下单履约 → 互评信用"的完整交易闭环，先以单体形式实现，再随课程进度逐步完成数据库持久化、服务拆分、认证、消息、事务、监控和部署。

## 业务背景

在校园及周边社区中，学生和居民手里常有大量闲置物品（教材、电子产品、生活用品等）需要转手，但现有渠道存在几个实际问题：

- **信息分散**：靠班级群、朋友圈、公告栏零散发布，物品难以被检索，买家找不到、卖家卖不掉。
- **沟通低效**：议价和确认细节依赖私聊，记录容易丢失，双方对成交条件容易产生分歧。
- **缺少信任背书**：陌生人之间交易，无法判断对方是否真实、靠谱，容易出现虚假描述、爽约、纠纷。
- **交易流程不规范**：下单、付款、发货、收货没有统一的状态跟踪，出了问题难以追溯。

拾光集希望通过线上平台，把"发布、沟通、成交、评价"标准化，降低交易双方的沟通成本和信任成本。

## 目标用户及需求

| 角色 | 说明 | 核心需求 |
|---|---|---|
| 买家 | 有闲置物品购买需求的学生和居民 | 快速搜索到合适商品；能与卖家沟通议价；下单流程清晰；能参考卖家信用和历史评价 |
| 卖家 | 有闲置物品出售需求的学生和居民 | 方便发布和管理商品；及时收到咨询和订单通知；订单状态一目了然；积累良好信用 |
| 平台管理员 | 平台运营与审核人员 | 审核商品内容是否合规；处理违规商品和用户；仲裁交易纠纷 |

> 买家和卖家不是两类固定的人：同一个注册用户在购买时是买家，在出售时是卖家。

## 选题说明

### 选择该题目的原因

1. **业务场景真实贴近生活**：闲置物品交易是校园及周边社区的高频需求，问题和用户都清晰具体。
2. **多角色诉求差异明显**：买家、卖家、管理员各有独立的功能诉求，不需要为了凑角色而硬加功能。
3. **技术需求由业务自然产生**：实名与信用需要认证，买卖沟通需要消息，下单锁库存和支付需要事务，各类服务有清晰的边界，后续课程任务都有真实的业务理由。
4. **与课堂示例有区别**：本项目不是校园选课系统的变体，业务规则和数据模型均独立设计。

### 项目的初步边界

- **本学期聚焦**：商品发布与搜索、买卖议价沟通、下单与模拟支付、交易互评与信用分。
- **暂不实现**：真实第三方支付、物流轨迹跟踪、个性化推荐算法。

### 为什么适合在后续课程中逐步演进

| 后续课程任务 | 在本项目中的自然需求 |
|---|---|
| 数据库持久化 | 用户、商品、订单、消息、评价都有明确的实体和关系 |
| 服务拆分 | 用户、商品、订单、聊天、评价五个模块职责清晰、边界明确 |
| 认证 | 交易涉及身份真实性，需要登录鉴权和角色权限区分 |
| 消息 | 买卖议价聊天、下单和发货通知天然适合异步消息 |
| 事务 | "锁定库存、支付、通知发货"跨越多个服务，需要保证一致性 |
| 监控 | 搜索、下单等热点接口需要限流熔断和指标观测 |
| 部署 | 多个服务需要容器化和统一编排 |

## 项目目标与适用场景

### 项目目标

- **业务上**：做一个能完整跑通交易流程的平台。买家能找到商品、和卖家谈价、下单付款；卖家能发布商品、发货、收到评价；管理员能把关商品内容、处理纠纷。信用分的作用是让陌生人之间多一点信任。
- **课程上**：这个项目会贯穿整个学期。先做出功能完整的单体版本，再一步步补上持久化、认证、服务拆分、消息、事务、监控和部署，每一步改造都尽量有真实的业务原因，而不是为了用技术而用技术。

### 适用场景

- 毕业季或换学期时，学生转让教材、电子产品、宿舍用品
- 校园周边社区的居民转让闲置家电、家具、母婴用品
- 同一校区或社区内的同城面交，当面验货

## 用户角色与权限

各角色的需求在前面的表里已经写了，下面这张表是在此基础上，把每个功能具体划给哪个角色。

| 功能 | 买家 | 卖家 | 管理员 |
|---|:---:|:---:|:---:|
| 注册、登录、实名认证 | ✅ | ✅ | ✅ |
| 浏览、搜索商品 | ✅ | ✅ | ✅ |
| 发布、编辑、上下架商品 | — | ✅ | — |
| 审核商品、管理分类 | — | — | ✅ |
| 议价聊天 | ✅ | ✅ | — |
| 下单、模拟支付 | ✅ | — | — |
| 发货 | — | ✅ | — |
| 确认收货 | ✅ | — | — |
| 互评 | ✅ | ✅ | — |
| 处理违规用户、仲裁纠纷 | — | — | ✅ |

## 功能模块划分

整个系统分成五个模块，每个模块只负责自己那一块业务，下面先用一张图看整体结构，再分别说每个模块有哪些功能。

```mermaid
graph TD
    A[拾光集二手交易平台] --> B[用户服务]
    A --> C[商品服务]
    A --> D[订单服务]
    A --> E[聊天服务]
    A --> F[评价服务]

    B --> B1[注册登录]
    B --> B2[实名认证]
    B --> B3[信用分]
    B --> B4[违规用户处理]

    C --> C1[发布/编辑/上下架]
    C --> C2[分类与搜索]
    C --> C3[管理员审核]

    D --> D1[下单与库存锁定]
    D --> D2[模拟支付]
    D --> D3[订单状态流转]
    D --> D4[纠纷处理]

    E --> E1[议价咨询]
    E --> E2[消息记录]

    F --> F1[交易互评]
    F --> F2[信用分联动]
```

### 用户服务（user-service）

| 功能 | 说明 | 使用角色 |
|---|---|---|
| 注册登录 | 用用户名和密码注册、登录 | 全部 |
| 实名认证 | 提交身份信息，管理员审核通过后拿到认证标识 | 买家、卖家 |
| 个人主页 | 展示昵称、信用分、我发布的商品、我的订单 | 全部 |
| 信用分 | 新用户有一个初始分，随交易评价上下浮动，商品页会显示卖家的信用分 | 买家、卖家 |
| 违规用户处理 | 对违规用户警告或封禁 | 管理员 |

### 商品服务（item-service）

| 功能 | 说明 | 使用角色 |
|---|---|---|
| 发布商品 | 填写标题、描述、价格、分类、成色、图片、数量 | 卖家 |
| 编辑与上下架 | 修改商品信息，主动下架或重新上架 | 卖家 |
| 商品审核 | 新发布的商品要先审核，通过后才会展示给别人 | 管理员 |
| 分类管理 | 维护商品分类，比如教材、数码、生活用品 | 管理员 |
| 搜索与筛选 | 按关键词、分类、价格区间查找，可按时间或价格排序 | 全部 |
| 商品详情 | 展示商品信息、卖家信息和卖家信用分 | 全部 |
| 库存管理 | 提供库存的查询、锁定和释放，给订单服务调用。二手商品大多只有一件，库存默认是 1 | 系统内部 |

### 订单服务（order-service）

| 功能 | 说明 | 使用角色 |
|---|---|---|
| 下单 | 检查商品是否还能买、锁定库存、生成订单 | 买家 |
| 模拟支付 | 用模拟流程代替真实支付，支付后更新订单状态 | 买家 |
| 发货与确认收货 | 卖家标记发货，买家确认收货后订单完成 | 卖家、买家 |
| 取消订单 | 待支付时买家可以取消，超时未支付会自动取消，取消后释放库存 | 买家、系统 |
| 订单查询 | 分别查看"我买到的"和"我卖出的" | 买家、卖家 |
| 纠纷处理 | 处理买卖双方的争议，必要时裁定取消订单 | 管理员 |

### 聊天服务（chat-service）

| 功能 | 说明 | 使用角色 |
|---|---|---|
| 会话创建 | 买家针对某个商品向卖家发起咨询 | 买家 |
| 收发消息 | 双方在会话里互发文字消息 | 买家、卖家 |
| 议价 | 买家提出报价，卖家可以接受或拒绝，接受后按这个价格成交 | 买家、卖家 |
| 历史记录与未读提醒 | 保留聊天记录，标记未读消息 | 买家、卖家 |

### 评价服务（review-service）

| 功能 | 说明 | 使用角色 |
|---|---|---|
| 交易互评 | 订单完成后，买卖双方各评价对方一次（评分加文字） | 买家、卖家 |
| 评价查询 | 按用户或商品查看历史评价 | 全部 |
| 信用分联动 | 评价完成后通知用户服务，更新被评价者的信用分 | 系统内部 |

## 核心业务流程

### 流程一：从发布商品到完成评价

这是整个系统最主要的一条流程，把五个模块都串起来了：

1. 卖家在商品服务发布商品，提交后进入待审核状态。
2. 管理员审核通过，商品上架并对外展示。
3. 买家搜索或浏览，查看商品详情和卖家信用分。
4. 买家在聊天服务里发起咨询，和卖家沟通并议价，卖家接受报价。
5. 买家在订单服务下单，订单服务请求商品服务锁定库存，订单进入"待支付"。
6. 买家完成模拟支付，订单进入"待发货"，同时通知卖家。
7. 卖家发货，订单进入"已发货"。
8. 买家确认收货，订单进入"已完成"。
9. 买卖双方互评，评价服务通知用户服务更新信用分。

```mermaid
sequenceDiagram
    participant Seller as 卖家
    participant ItemSvc as 商品服务
    participant Buyer as 买家
    participant ChatSvc as 聊天服务
    participant OrderSvc as 订单服务
    participant ReviewSvc as 评价服务
    participant UserSvc as 用户服务

    Seller->>ItemSvc: 发布商品（待审核，管理员审核后上架）
    Buyer->>ItemSvc: 搜索 / 浏览商品
    Buyer->>ChatSvc: 发起咨询 / 议价
    ChatSvc-->>Seller: 转发消息
    Seller-->>ChatSvc: 回复 / 接受报价
    Buyer->>OrderSvc: 下单
    OrderSvc->>ItemSvc: 锁定商品库存
    OrderSvc->>OrderSvc: 模拟支付，更新订单状态
    OrderSvc-->>Seller: 通知发货
    Seller->>OrderSvc: 标记已发货
    Buyer->>OrderSvc: 确认收货
    Buyer->>ReviewSvc: 评价卖家
    Seller->>ReviewSvc: 评价买家
    ReviewSvc->>UserSvc: 更新双方信用分
```

### 订单状态流转

订单是流程里状态变化最多的部分，单独画一张图理清楚：

```mermaid
stateDiagram-v2
    [*] --> 待支付: 买家下单并锁定库存
    待支付 --> 待发货: 支付成功
    待支付 --> 已取消: 买家取消或超时未支付
    待发货 --> 已发货: 卖家发货
    待发货 --> 已取消: 纠纷裁定取消
    已发货 --> 已完成: 买家确认收货
    已完成 --> [*]
    已取消 --> [*]
```

### 异常情况

| 情况 | 处理方式 |
|---|---|
| 议价没谈拢 | 卖家拒绝报价，买家可以重新报价或者放弃，这时不会产生订单 |
| 商品已经被别人买走 | 下单时锁定库存失败，提示买家商品已售出 |
| 超时未支付 | 订单自动取消，释放之前锁定的库存 |
| 交易纠纷 | 买卖双方发起申请，管理员介入，必要时裁定取消订单 |
| 商品审核没通过 | 商品不上架，卖家修改后可以重新提交 |

## 项目范围

选题说明里提到过初步边界，这里把它展开。本学期先把主流程做完整，其他的先不碰，避免范围拉得太大做不完。

| 本学期实现 | 暂不实现 |
|---|---|
| 用户注册登录、实名认证、信用分展示 | 真实第三方支付，用模拟支付代替 |
| 商品发布、编辑、上下架、分类与搜索 | 物流轨迹跟踪，只保留"已发货 / 已收货"状态 |
| 管理员审核商品、处理违规 | 个性化推荐，只做基础的分类和关键词搜索 |
| 下单、库存锁定、模拟支付、订单状态流转 | 图片存储服务，图片先只保存链接 |
| 买卖双方议价聊天 | 实时推送（WebSocket），先做成记录消息、刷新查看 |
| 交易完成后的互评和信用分联动 | 优惠券、活动营销等运营功能 |

## 后续演进方向

下面是大致的演进顺序，具体以课程进度为准。

| 方向 | 计划 | 对应的业务需求 |
|---|---|---|
| 数据库持久化 | 各模块用 MySQL 存数据，先设计好表结构 | 用户、商品、订单这些数据需要长期保存 |
| 认证 | 已在网关统一验签并实施 BUYER/SELLER/ADMIN 角色校验，用户服务负责 JWT 登录签发与独立验签 | 交易涉及身份真实性，管理员功能需要权限隔离 |
| 服务拆分 | 用户、商品、订单、聊天、评价拆成独立的微服务 | 五个模块职责清楚，可以各自开发和扩容 |
| 消息 | 引入 RabbitMQ，处理聊天消息投递、下单和发货通知、信用分更新 | 议价聊天和各类通知本来就适合异步处理 |
| 事务 | 用本地消息表或 Seata 处理"锁库存、支付、通知发货"这条链路 | 下单同时涉及订单和商品两个服务，数据要保持一致 |
| 监控 | 用 Sentinel 做限流熔断，Prometheus 加 Grafana 看指标 | 搜索和下单是热点接口，需要保护和观测 |
| 部署 | 先用 Docker Compose 一键部署，之后视情况再考虑 K8s | 多个服务需要统一启动和管理 |

## 技术栈（规划中）

- 后端框架：Spring Boot、Spring Cloud
- 注册中心 / 配置中心：Nacos
- 网关：Spring Cloud Gateway
- 数据库：MySQL（各服务独立数据库）
- 消息队列：RabbitMQ
- 容器化：Docker / Docker Compose

### 第九周认证演示账号

| 用户 ID | 密码 | 角色 |
|---|---|---|
| buyer-1001 | BuyerDemo!2026 | BUYER |
| seller-1001 | SellerDemo!2026 | SELLER |
| seller-1002 | SellerDemo!2026 | SELLER |
| admin-1001 | AdminDemo!2026 | ADMIN |

以上仅为课程演示凭据。JWT 密钥通过本地 `.env` 的 `JWT_SECRET` 配置，不要提交真实密钥。登录及角色验证命令见 [`docs/homework/week-09/index.md`](docs/homework/week-09/index.md)。
## 课程信息

- 课程：微服务开发与实践
- 姓名：何衍慧
- 学号：2412190203

## 仓库用途

本仓库用于记录微服务课程的全部作业，包括需求分析、单体系统实现、逐步拆分为微服务的过程、测试、部署以及每周的文档整理。仓库结构随课程进度逐步完善，历史提交记录保持完整、可追溯。

## 目录说明

- `docs/homework/`：每周作业文档，按周次划分子目录
- `monolith/`：Spring Boot 单体工程（Maven），第 3 周创建

## 运行说明

Spring Boot 单体工程位于 `monolith/`，实现商品查询、下单和订单取消流程。商品与订单通过 Spring Data JPA 保存到本地 MySQL；自动化测试使用独立的内存 H2 数据库。

### 环境要求

- Java 25
- Maven：工程自带 Maven Wrapper（`mvnw`），不用另外安装 Maven
- Spring Boot 4.0.8
- MySQL 8.0 或更新版本（本地运行应用时需要）

### 本地 MySQL 安装与配置

1. 使用 MySQL 官方安装程序安装并启动 MySQL Server 8.0+，同时安装 MySQL 命令行客户端；Windows 可使用 MySQL Installer。
2. 通过管理员账户登录 MySQL 并创建应用数据库和本地账号（将示例密码替换为你自己的密码）：

```sql
CREATE DATABASE secondlight CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER 'secondlight'@'localhost' IDENTIFIED BY 'replace-with-your-password';
GRANT ALL PRIVILEGES ON secondlight.* TO 'secondlight'@'localhost';
```

3. 在启动应用的终端设置连接参数。PowerShell 示例：

```powershell
$env:DB_URL = "jdbc:mysql://localhost:3306/secondlight?useUnicode=true&characterEncoding=utf8&serverTimezone=UTC"
$env:DB_USERNAME = "secondlight"
$env:DB_PASSWORD = "replace-with-your-password"
```

Bash 环境示例：

```bash
export DB_URL='jdbc:mysql://localhost:3306/secondlight?useUnicode=true&characterEncoding=utf8&serverTimezone=UTC'
export DB_USERNAME=secondlight
export DB_PASSWORD='replace-with-your-password'
```

`DB_URL` 默认连接本机 `secondlight` 数据库，用户名默认 `secondlight`，密码默认空；如数据库账号设置了密码，必须设置 `DB_PASSWORD`。不要把真实密码提交到 Git。Hibernate 会在首次启动时创建或更新表，应用启动时会补齐缺失的演示商品。

### 启动与测试

先进入 `monolith/` 目录，再执行测试和启动命令：

```bash
./mvnw test              # 运行测试（使用独立的内存 H2 数据库，不需要启动 MySQL）
./mvnw spring-boot:run   # 启动应用（使用上面配置的本地 MySQL）
```

应用默认运行在 8080 端口，没有修改。

MySQL 启动后可检查表和演示数据（输入 `secondlight` 账号密码）：

```bash
mysql -u secondlight -p -D secondlight -e "SHOW TABLES; SELECT id,title,status FROM items;"
```

重复启动应用不会重复创建演示商品；演示商品已售出时不会被重置。

### Docker Compose 启动

在仓库根目录复制环境变量模板。`.env` 只用于本地运行，已被 `.gitignore` 忽略，
不要将其中的真实密码提交到 Git：

```powershell
if (!(Test-Path .env)) { Copy-Item .env.example .env }
docker compose up -d --build
docker compose ps
docker compose logs --tail 100 app
docker compose down
```

应用通过 Compose 网络中的服务名 `mysql` 连接数据库，连接地址为
`jdbc:mysql://mysql:3306/secondlight...`；宿主机访问应用使用
`http://localhost:8080`。`MYSQL_PORT` 仅控制 MySQL 暴露到宿主机的端口，
`mysql` 容器内部端口仍为 `3306`。如果宿主机的 `3306` 已被占用，可在 `.env`
中将 `MYSQL_PORT` 改为 `3307` 或其他空闲端口。

### 接口地址

启动后可以访问：

| 说明 | 地址 |
|---|---|
| 问候接口 | `GET http://localhost:8080/api/hello` |
| 商品列表 | `GET http://localhost:8080/api/items` |
| 商品详情 | `GET http://localhost:8080/api/items/item-1001` |
| 创建订单 | `POST http://localhost:8080/api/orders` |
| 查询订单 | `GET http://localhost:8080/api/orders` |
| 取消订单 | `POST http://localhost:8080/api/orders/{orderId}/cancel` |
| 健康检查 | `GET http://localhost:8080/actuator/health`（返回 `UP`） |

容器启动后可以直接验证：

```bash
curl -i http://localhost:8080/actuator/health
curl -i http://localhost:8080/api/items/item-1001
```

创建订单：

```bash
curl -i -X POST http://localhost:8080/api/orders \
  -H 'Content-Type: application/json' \
  -d '{"itemId":"item-1002","buyerId":"buyer-1001"}'
```

记录返回的订单 `id` 后查询订单：

```bash
curl -i http://localhost:8080/api/orders/{orderId}
```

运行结果和截图见 [第 4 周作业记录](docs/homework/week-04/index.md)；数据库表结构见 [数据库设计](docs/database.md)。

### 后续课程内容

- 用户认证、真实支付、服务拆分等后续课程内容

## 课程作业记录

- [第1周：开发环境与个人仓库](docs/homework/week-01/index.md)
- [第2周：项目选题与功能规划](docs/homework/week-02/index.md)
- [第3周：项目提案与 Spring Boot 起步](docs/homework/week-03/index.md)
- [第4周：单体应用与数据库持久化](docs/homework/week-04/index.md)
- [第6周：微服务拆分](docs/homework/week-06/index.md)
- [第7周：Nacos 服务注册与发现](docs/homework/week-07/index.md)

### 第六周微服务本地测试

三个服务分别是 `user-service`（8083）、`item-service`（8081）和
`order-service`（8082）。每个服务都有独立的 `pom.xml`、配置、Controller、
Service 和测试。

在仓库根目录执行测试：

```bash
./monolith/mvnw -B -f services/user-service/pom.xml test
./monolith/mvnw -B -f services/item-service/pom.xml test
./monolith/mvnw -B -f services/order-service/pom.xml test
```

创建订单前，`order-service` 通过 `DiscoveryClient` 按服务名
`item-service` 获取当前实例，再使用实例地址请求商品详情；不再配置固定的
`ITEM_SERVICE_URL`。连接超时和读取超时分别由 `ITEM_CONNECT_TIMEOUT_MS`、
`ITEM_READ_TIMEOUT_MS` 配置。商品不存在或商品服务无可用实例时返回明确错误，
不会跳过校验保存订单。

### 第六周微服务 Compose 烟测

根目录的 `compose.yaml` 编排三个微服务，不再启动单体应用。执行：

```bash
./scripts/smoke-test.sh
```

脚本会检查实际映射的 Nacos 控制台
`http://localhost:${NACOS_CONSOLE_PORT:-18081}/`、三个 MySQL 数据库和三个
Actuator 健康接口，并验证订单服务通过
服务发现调用商品服务、商品服务下线后的 `503`、失败请求不新增订单，以及
商品服务恢复后的 `201`。三个服务分别使用
独立数据库、账号和命名数据卷，跨服务不直接读写其他服务的数据表。

### 第七周 Nacos 服务注册

本周在三个既有微服务中接入 Nacos Discovery，服务名保持为
`user-service`、`item-service` 和 `order-service`。Nacos 使用
`nacos/nacos-server:v3.2.4`，控制台、服务端和 SDK 通信端口分别为
`18081`、`18848` 和 `19848`（容器内仍为 `8080`、`8848` 和 `9848`）。业务服务只配置 Discovery Starter，不引入
Config Starter；测试仍不依赖真实 Nacos 或 MySQL。

先准备本地环境变量。不要把 `.env` 提交到 Git；其中
`NACOS_AUTH_TOKEN` 应使用本地随机的 Base64 密钥，`NACOS_USERNAME` 和
`NACOS_PASSWORD` 填写 Nacos 管理员初始化并改密后的账号密码：

```powershell
if (!(Test-Path .env)) { Copy-Item .env.example .env }
# 编辑 .env，替换所有 replace-with-* 占位值
```

使用 WSL Ubuntu 时，在仓库根目录执行 `test -f .env || cp .env.example .env`，再运行
`chmod 600 .env`。用 `openssl rand -base64 32` 生成 `NACOS_AUTH_TOKEN`，
用 `openssl rand -hex 32` 分别为 `JWT_SECRET`、`NACOS_AUTH_IDENTITY_KEY`
和 `NACOS_AUTH_IDENTITY_VALUE` 生成随机值，再填入本地 `.env`。
单体数据库的 `MYSQL_PASSWORD` 与 `DB_PASSWORD` 应填写相同的本地密码。
微服务 Compose 中的数据库默认密码仅用于课程演示。

运行 `docker compose config --quiet` 校验配置，运行 `git check-ignore -v .env` 检查忽略规则。

按“先初始化、后注册”的顺序启动：

```bash
# 1. 只启动 Nacos
docker compose up -d nacos
docker compose ps nacos

# 2. Nacos 3.2 首次没有默认管理员密码，先通过本地 API 初始化
$env:NACOS_ADMIN_PASSWORD = "replace-with-a-local-password"
curl.exe -X POST http://localhost:18848/nacos/v3/auth/user/admin `
  -H "Content-Type: application/x-www-form-urlencoded" `
  --data-urlencode "password=$env:NACOS_ADMIN_PASSWORD"
# 3. 浏览器打开 http://localhost:18081，用 nacos 和该密码登录控制台
# 4. 将该密码写入 .env 的 NACOS_PASSWORD，再启动数据库和三个业务服务
docker compose up -d user-db item-db order-db user-service item-service order-service
docker compose ps
```

控制台的服务列表应在 `DEFAULT_GROUP` 中显示三个服务及实例地址：
`user-service:8083`、`item-service:8081`、`order-service:8082`。业务服务仅在 Compose 网络内提供访问，宿主机通过网关访问业务 API。可运行
`bash scripts/smoke-test.sh` 从 Compose 网络内核验服务健康、下单及故障恢复。

测试时各服务的 `NACOS_DISCOVERY_ENABLED` 默认值为 `false`，单元测试不会连接
真实 Nacos；订单服务测试使用模拟的 `DiscoveryClient` 和远程商品响应。分别进入
各服务目录执行：

```bash
cd services/user-service && ../../monolith/mvnw -B test
cd ../item-service && ../../monolith/mvnw -B test
cd ../order-service && ../../monolith/mvnw -B test
```

烟测脚本从仓库根目录执行，任一控制台、数据库、健康接口或业务断言失败都会以
非零状态退出，不会继续报告成功。

第七周部署记录和截图见 [第七周作业记录](docs/homework/week-07/index.md)。

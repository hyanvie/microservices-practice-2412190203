# 拾光集 · 二手交易平台（SecondLight）

> 面向校园及周边社区的二手物品交易微服务系统，是《微服务开发与实践》课程本学期持续演进的唯一项目。

## 项目简介

拾光集是一个面向校园及周边社区的二手交易平台，为学生和居民提供闲置物品发布、浏览搜索、下单履约与交易评价服务，实现“发布商品 → 浏览搜索 → 下单 → 模拟支付 → 发货 → 确认收货 → 双方互评”的交易闭环。

项目从单体应用演进为微服务架构，由用户、商品、订单、评价四个业务服务和独立 API 网关组成，接入数据库持久化、身份认证、注册发现、配置管理与异步消息，以 HTTP API 形式交付。

## 选题说明

### 选择该题目的原因

1. **业务场景真实贴近生活**：闲置物品交易是校园及周边社区的高频需求，问题和用户都清晰具体。
2. **多角色诉求差异明显**：买家、卖家、管理员各有独立的功能诉求，不需要为了凑角色而硬加功能。
3. **技术需求由业务自然产生**：当前交易需要身份认证、服务间库存协调和订单事件通知，因此引入 JWT、Feign 与 RabbitMQ；实名、聊天和信用分仍属规划。
4. **与课堂示例有区别**：本项目不是校园选课系统的变体，业务规则和数据模型均独立设计。

## 业务背景与功能

### 业务背景

在校园及周边社区中，学生和居民手里常有大量闲置物品（教材、电子产品、生活用品等）需要转手，但现有渠道存在几个实际问题：

- **信息分散**：靠班级群、朋友圈、公告栏零散发布，物品难以被检索，买家找不到、卖家卖不掉。
- **沟通低效**：议价和确认细节依赖私聊，记录容易丢失，双方对成交条件容易产生分歧。
- **缺少信任背书**：陌生人之间交易，无法判断对方是否真实、靠谱，容易出现虚假描述、爽约、纠纷。
- **交易流程不规范**：下单、付款、发货、收货没有统一的状态跟踪，出了问题难以追溯。

拾光集希望通过线上平台，把“发布、沟通、成交、评价”标准化，降低交易双方的沟通成本和信任成本。

### 项目目标与适用场景

#### 项目目标

- **业务上**：当前通过 API 跑通商品发布、搜索、下单、模拟支付、履约与互评。议价、商品审核、纠纷处理和信用分属于后续目标。
- **课程上**：先实现单体商品查询、下单与取消，再演进为微服务并补充认证、配置管理、异步消息和容器部署；分布式事务与完整监控尚未接入。

#### 适用场景

- 毕业季或换学期时，学生转让教材、电子产品、宿舍用品
- 校园周边社区的居民转让闲置家电、家具、母婴用品
- 同一校区或社区内的同城面交，当面验货

### 用户角色

| 角色 | 说明 | 核心需求 |
|---|---|---|
| 买家 | 有闲置物品购买需求的学生和居民 | 快速搜索到合适商品；能与卖家沟通议价；下单流程清晰；能参考卖家信用和历史评价 |
| 卖家 | 有闲置物品出售需求的学生和居民 | 方便发布和管理商品；及时收到咨询和订单通知；订单状态一目了然；积累良好信用 |
| 平台管理员 | 平台运营与审核人员 | 审核商品内容是否合规；处理违规商品和用户；仲裁交易纠纷 |

> 业务设计允许同一用户兼具买家和卖家身份；当前账号仅支持单一 BUYER 或 SELLER 角色，演示时分别使用买家、卖家账号。管理员业务属于规划功能。

#### 角色权限设计

下表描述当前通过网关访问时的权限。角色限制由网关执行，业务服务进一步检查归属或订单参与者身份。

| 当前功能 | 权限与范围 |
| --- | --- |
| 注册 | 公开接口；只允许注册 BUYER 或 SELLER |
| 登录 | 使用已有用户 ID 与密码；ADMIN 使用预置演示账号 |
| 浏览、标题搜索、商品详情 | 公开访问 |
| 发布商品 | SELLER |
| 商品上下架 | SELLER 且为商品属主；被订单预留的商品禁止手动上下架 |
| 旧版库存预留接口 | `POST /api/items/{itemId}/reserve` 保留兼容入口，网关要求 BUYER；直接调用仅将商品设为不可售，不创建订单或预留记录，正常交易应通过下单接口 |
| 下单、模拟支付、收货、待支付取消 | BUYER；订单操作必须为该订单买家 |
| 发货 | SELLER 且为该订单卖家 |
| 个人订单列表 | 已认证用户，可分别查询本人的买入和卖出记录，不限制当前账号角色 |
| 订单详情 | 已认证的订单参与者 |
| 创建评价 | BUYER 或 SELLER，且为已完成订单的参与者；每方限一次 |
| 用户收到的评价与评分统计 | 公开访问 |
| 买家、卖家身份查询与管理员身份演示接口 | 分别要求 BUYER、SELLER、ADMIN；只返回身份信息 |

实名认证、商品编辑、分类管理、审核、聊天、违规用户处理与仲裁尚未实现。管理员身份演示接口不提供实际运营管理能力。

### 主要功能

平台围绕用户身份、商品管理、订单履约和交易评价组织业务，实际包含用户、商品、订单、评价四个业务服务及独立 API 网关。当前没有聊天服务，也没有站内聊天或议价接口。下图展示当前已实现的业务能力。

```mermaid
%%{init: {"themeVariables":{"fontSize":"20px"},"flowchart":{"nodeSpacing":12,"rankSpacing":28}}}%%
flowchart TB
    P["拾光集<br/>二手交易平台"]

    subgraph U["用户服务"]
        direction TB
        U1["注册登录"]
        U2["JWT<br/>身份认证"]
        U3["角色权限"]
        U1 ~~~ U2 ~~~ U3
    end

    subgraph I["商品服务"]
        direction TB
        I1["商品发布"]
        I2["商品上下架"]
        I3["浏览与搜索"]
        I4["商品详情"]
        I5["库存管理"]
        I1 ~~~ I2 ~~~ I3 ~~~ I4 ~~~ I5
    end

    subgraph O["订单服务"]
        direction TB
        O1["下单与<br/>库存锁定"]
        O2["模拟支付"]
        O3["发货与收货"]
        O4["待支付<br/>订单取消"]
        O5["订单查询"]
        O1 ~~~ O2 ~~~ O3 ~~~ O4 ~~~ O5
    end

    subgraph R["评价服务"]
        direction TB
        R1["交易互评"]
        R2["评价查询"]
        R3["评分统计"]
        R1 ~~~ R2 ~~~ R3
    end

    P --> U
    P --> I
    P --> O
    P --> R

    classDef feature fill:#e6f1fa,stroke:#91afc8,color:#164e80,stroke-width:1.5px
    class P,U1,U2,U3,I1,I2,I3,I4,I5,O1,O2,O3,O4,O5,R1,R2,R3 feature
    style U fill:#f6fafe,stroke:#91afc8,color:#164e80
    style I fill:#f6fafe,stroke:#91afc8,color:#164e80
    style O fill:#f6fafe,stroke:#91afc8,color:#164e80
    style R fill:#f6fafe,stroke:#91afc8,color:#164e80
```

#### 用户服务（user-service）

| 功能 | 说明 | 使用角色 | 实现状态 |
| --- | --- | --- | --- |
| 注册登录 | 注册时填写用户 ID、密码及 BUYER 或 SELLER 角色；登录时填写用户 ID 和密码 | 全部 | 已实现；ADMIN 使用预置账号 |
| 实名认证 | 提交身份信息，管理员审核通过后拿到认证标识 | 买家、卖家 | 规划 |
| 个人主页 | 展示昵称、信用分、我发布的商品、我的订单 | 全部 | 规划；当前无页面 |
| 信用分 | 新用户有一个初始分，随交易评价上下浮动，商品页会显示卖家的信用分 | 买家、卖家 | 规划 |
| 违规用户处理 | 对违规用户警告或封禁 | 管理员 | 规划 |

#### 商品服务（item-service）

| 功能 | 说明 | 使用角色 | 实现状态 |
| --- | --- | --- | --- |
| 发布商品 | 填写标题、描述、价格、分类、成色、图片、数量 | 卖家 | 已实现标题与价格发布，其余字段规划 |
| 编辑与上下架 | 修改商品信息，主动下架或重新上架 | 卖家 | 已实现属主上下架；编辑规划 |
| 商品审核 | 新发布的商品要先审核，通过后才会展示给别人 | 管理员 | 规划 |
| 分类管理 | 维护商品分类，比如教材、数码、生活用品 | 管理员 | 规划 |
| 搜索与筛选 | 按关键词、分类、价格区间查找，可按时间或价格排序 | 全部 | 已实现标题搜索；分类、价格筛选和排序规划 |
| 商品详情 | 展示商品信息、卖家信息和卖家信用分 | 全部 | 已返回商品基本信息与卖家 ID；信用分规划 |
| 库存管理 | 提供库存的查询、锁定和释放，给订单服务调用。二手商品大多只有一件，库存默认是 1 | 系统内部 | 已实现单件库存预留与释放；保留旧版预留接口 |

#### 订单服务（order-service）

| 功能 | 说明 | 使用角色 | 实现状态 |
| --- | --- | --- | --- |
| 下单 | 检查商品是否还能买、锁定库存、生成订单 | 买家 | 已实现 |
| 模拟支付 | 用模拟流程代替真实支付，支付后更新订单状态 | 买家 | 已实现 |
| 发货与确认收货 | 卖家标记发货，买家确认收货后订单完成 | 卖家、买家 | 已实现 |
| 取消订单 | 待支付时买家可以取消，超时未支付会自动取消，取消后释放库存 | 买家、系统 | 已实现主动取消；超时取消规划 |
| 订单查询 | 分别查看“我买到的”和“我卖出的” | 买家、卖家 | 已实现 |
| 纠纷处理 | 处理买卖双方的争议，必要时裁定取消订单 | 管理员 | 规划 |

#### 评价服务（review-service）

| 功能 | 说明 | 使用角色 | 实现状态 |
| --- | --- | --- | --- |
| 交易互评 | 订单完成后，买卖双方各评价对方一次（评分加文字） | 买家、卖家 | 已实现 |
| 评价查询 | 按用户或商品查看历史评价 | 全部 | 已实现按用户查询；按商品查询规划 |
| 信用分联动 | 评价完成后通知用户服务，更新被评价者的信用分 | 系统内部 | 规划 |

### 核心业务流程

#### 当前交易流程

1. 卖家填写标题和价格发布商品，商品直接可售；买家浏览或按标题关键词搜索。
2. 买家按标价下单，订单服务通过商品服务预留库存，保存待支付订单。
3. 订单服务在保存订单后发布 `OrderCreated` 事件，并等待 RabbitMQ 确认（最长 3 秒）；用户服务异步消费并记录通知处理日志，尚不向用户发送实时提醒。发布失败仅记录日志，不回滚订单。
4. 买家模拟支付，卖家发货，买家确认收货，订单依次进入待发货、已发货、已完成状态。
5. 买卖双方各评价对方一次；评价服务校验订单状态与参与者，保存评分和文字评价，并提供评价查询与统计。
6. 待支付订单可由买家主动取消并释放库存；已完成订单的商品保持不可售状态（使用 `onSale` 与预留记录控制，没有独立的“已售出”状态字段）。

#### 核心交易流程图

下图对应实际服务：商品发布后直接可售，买家按标价下单；用户服务消费订单事件后仅记录日志。评价服务在创建评价时调用订单服务校验订单与参与者，尚无信用分联动。图中订单可继续支付或由买家主动取消；完成交易后双方独立评价，不要求先后顺序。

```mermaid
%%{init: {"theme":"base","themeVariables":{"fontSize":"18px","actorBkg":"#e6f1fa","actorBorder":"#91afc8","actorTextColor":"#164e80","signalColor":"#334155","signalTextColor":"#164e80"},"sequence":{"actorMargin":12,"width":88,"height":48,"messageMargin":30,"messageFontSize":18,"noteFontSize":17,"actorFontSize":18,"wrap":true,"mirrorActors":true}}}%%
sequenceDiagram
    participant S as 卖家
    participant I as 商品服务
    participant B as 买家
    participant O as 订单服务
    participant M as RabbitMQ
    participant U as 用户服务
    participant R as 评价服务

    S->>U: 卖家注册 / 登录，获取 JWT
    B->>U: 买家注册 / 登录，获取 JWT
    S->>I: 发布商品<br/>直接可售
    B->>I: 浏览 / 标题搜索<br/>查看详情
    B->>O: 按标价<br/>提交订单
    O->>I: 查询商品<br/>校验可售及禁止自购
    O->>I: 按订单 ID 预留库存
    O->>O: 保存<br/>待支付订单
    O->>M: 发布<br/>OrderCreated
    M-->>O: 发布确认<br/>最长等待 3 秒
    M-->>U: 异步消费<br/>并记录日志
    B->>O: 模拟支付<br/>待发货
    S->>O: 卖家发货，已发货
    B->>O: 确认收货<br/>已完成
    par 双方独立评价
        B->>R: 买家评价卖家
        R->>O: 查询订单，校验完成状态及参与者
        R->>R: 保存评分<br/>与文字评价
    and
        S->>R: 卖家评价买家
        R->>O: 查询订单，校验完成状态及参与者
        R->>R: 保存评分<br/>与文字评价
    end
```

> 业务请求统一经 API 网关。待支付时买家可取消订单并释放库存。订单创建事件由用户服务异步消费并记录日志，消息发布失败不会回滚已保存订单。

#### 订单状态流转

当前实现的订单状态与操作如下；超时取消和纠纷裁定取消尚未实现。

```mermaid
stateDiagram-v2
    state "待支付" as PENDING_PAYMENT
    state "待发货" as PENDING_SHIPMENT
    state "已发货" as SHIPPED
    state "已完成" as COMPLETED
    state "已取消" as CANCELLED
    [*] --> PENDING_PAYMENT: 买家下单并锁定库存
    PENDING_PAYMENT --> PENDING_SHIPMENT: 买家模拟支付
    PENDING_SHIPMENT --> SHIPPED: 卖家发货
    SHIPPED --> COMPLETED: 买家确认收货
    PENDING_PAYMENT --> CANCELLED: 买家取消并释放库存
    COMPLETED --> [*]
    CANCELLED --> [*]
```

#### 异常处理与规划

| 情况 | 处理方式 |
|---|---|
| 商品已下架或被订单预留 | 下单时检查或预留库存失败，提示商品当前不可购买 |
| 超时未支付（规划） | 计划自动取消并释放库存；当前需买家主动取消 |
| 交易纠纷（规划） | 买卖双方发起申请，管理员介入，必要时裁定取消订单 |
| 商品审核未通过（规划） | 商品不上架，卖家修改后可以重新提交 |

### 实现范围

当前可运行链路为：卖家发布商品后直接可售 → 买家搜索并按商品价格下单 → 预留库存 → 模拟支付 → 卖家发货 → 买家收货 → 双方互评。待支付订单可主动取消并释放库存，尚无超时自动取消或纠纷裁定取消。注册账号当前为单一 BUYER 或 SELLER 角色；ADMIN 演示身份不表示管理员业务已经实现。

| 模块 | 当前实现 | 尚未实现的原始规划 |
| --- | --- | --- |
| 用户服务 | 注册登录、JWT 签发、角色与个人身份查询 | 实名认证、个人主页、信用分联动、违规用户处理 |
| 商品服务 | 标题与价格发布、属主上下架、详情、可售列表、标题关键词搜索、库存预留与释放 | 编辑、分类、图片管理、管理员审核、价格区间筛选 |
| 订单服务 | 买入/卖出列表、参与者查询、下单、模拟支付、发货、收货、待支付取消 | 真实支付、物流轨迹、超时自动取消、纠纷仲裁 |
| 评价服务 | 已完成订单双方各评一次、按被评价用户查询收到的评价、评价数量与平均分 | 按商品查询、信用分联动 |

商品以一件闲置物品为库存单位，通过可售状态和订单预留记录控制购买。发布后直接可售，不经过审核；商品列表按商品 ID 排序，个人订单及评价列表按创建时间倒序，三类列表均最多返回 100 条，尚未实现完整分页。

## 系统架构

```mermaid
%%{init: {"themeVariables":{"fontSize":"20px"},"flowchart":{"curve":"linear","nodeSpacing":20,"rankSpacing":38}}}%%
flowchart TD
    C["HTTP API<br/>客户端"]
    N["Nacos 注册<br/>与配置中心"]
    G["API 网关<br/>Spring Cloud<br/>Gateway"]
    R["评价服务"]
    O["订单服务"]
    I["商品服务"]
    M["RabbitMQ"]
    U["用户服务"]

    RD[("评价数据库")]
    OD[("订单数据库")]
    ID[("商品数据库")]
    UD[("用户数据库")]

    C --> G
    G --> R
    G --> O
    G --> I
    G --> U

    R --> RD
    R -->|OpenFeign<br/>校验订单| O
    O --> OD
    O -->|OpenFeign<br/>库存管理| I
    O -->|发布订单事件| M
    I --> ID
    M -->|异步消费| U
    U --> UD

    N -.-> G
    N -.-> R
    N -.-> O
    N -.-> I
    N -.-> U

    classDef service fill:#e6f1fa,stroke:#91afc8,color:#164e80,stroke-width:1.5px
    classDef database fill:#e6f1fa,stroke:#91afc8,color:#164e80,stroke-width:1.5px
    class C,N,G,R,O,I,M,U service
    class RD,OD,ID,UD database
```

图中虚线表示 Nacos 注册发现关系。商品服务与订单服务同时使用 Nacos 配置中心进行日志级别热更新。

业务服务分别拥有独立 MySQL 数据库、账号和命名数据卷；跨服务只传业务 ID，通过 API 交互，不跨库读写。Controller 接收请求，Service 处理规则，JdbcTemplate 访问本服务数据。早期 `monolith/` 使用 Spring Data JPA，保留用于对照演进过程，不由当前根目录 Compose 启动。

## 技术栈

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

## 核心设计与解决的问题

| 遇到的问题 | 当前方案与原因 | 限制 |
| --- | --- | --- |
| 单体商品、订单职责耦合 | 按业务拆服务、数据独立，保留单体作历史对照 | 增加部署及故障处理成本 |
| 容器地址变化、服务扩容 | Feign 按服务名发现下游，网关订单与评价路由使用 `lb://` | 用户、商品路由仍使用 Compose 固定服务名 HTTP 地址 |
| 伪造身份、操作他人订单 | 网关验签、角色校验并重建身份头，服务再校验商品与订单归属 | 内部服务信任身份头，必须保持内网隔离，不能直接暴露公网 |
| 同一商品重复购买 | 商品库条件更新与预留记录，释放时匹配商品和订单 ID | 未使用跨服务强一致事务 |
| 多实例并发推进订单 | SQL 同时匹配订单 ID 和原状态，检查更新行数 | 只保护本地订单状态 |
| 下单失败留下库存锁定 | 写单失败尝试补偿释放，已取消订单可重试取消以重试释放 | 进程中断仍可能留下补偿窗口 |
| 通知处理与下单耦合 | 订单落库后发布 RabbitMQ 事件，用户服务异步消费；发布方等待确认最长 3 秒 | 下单响应仍受发布及确认耗时影响；结果为日志，无事务发件箱、可靠发布补偿或死信队列 |
| 重复、越权评价 | API 校验订单状态与参与者，数据库联合唯一键防重复 | 尚未联动信用分 |
| 配置变更与热点查询 | 商品/订单日志级别热更新，网关固定窗口限流 | 默认每秒 10 次商品查询，计数仅在单个网关实例内 |

代码入口：[订单服务](services/order-service/src/main/java/com/zjgsu/hyh/service/OrderService.java)、[商品服务](services/item-service/src/main/java/com/zjgsu/hyh/service/ItemService.java)、[评价服务](services/review-service/src/main/java/com/zjgsu/hyh/review/ReviewService.java)。协议与安全边界见 [消息约定](docs/messaging.md)、[安全说明](docs/security.md)。当前未接入 Seata、Sentinel 或完整监控平台。

## 目录结构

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
└── docs/                   # 接口、设计、验收及开发记录
```

## 环境与配置

以下命令在 **Ubuntu / WSL Ubuntu Bash 的仓库根目录**执行。需要 Git、Docker Engine 或已启用 WSL 集成的 Docker Desktop、Docker Compose v2，以及 `curl`、`jq`、`openssl`。首次构建需联网获取镜像与依赖；容器构建不要求宿主机安装 Java/Maven。

### 工具与本地配置

```bash
git clone https://github.com/hyanvie/microservices-practice-2412190203.git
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

### 端口与访问范围

| 入口 | 默认地址或端口 | 用途 |
| --- | --- | --- |
| 网关 | `http://localhost:8080` | 所有外部业务 API |
| Nacos 控制台 | `http://localhost:18081` | 注册实例、配置管理 |
| Nacos 服务端 / SDK | `18848` / `19848` | 对应容器 `8848` / `9848` |
| RabbitMQ 管理台 | `http://localhost:15673` | 队列与消费情况 |
| 业务服务、MySQL | 仅 Compose 内网 | 不向宿主机直接暴露 |

端口冲突时调整 `GATEWAY_PORT`、`NACOS_*_PORT` 或 `RABBITMQ_MANAGEMENT_PORT`；改变端口后同步修改初始化命令、访问地址及支持 `BASE_URL` 的脚本参数。

## 部署与运行

### 初始化 Nacos

以下为当前版本首次部署流程；已有数据卷并完成管理员初始化时，跳过初始化请求，确保 `.env` 密码与现有账号一致。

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

### 启动完整系统

```bash
docker compose up -d --build
docker compose ps
curl -fsS http://localhost:8080/actuator/health
curl -fsS http://localhost:8080/api/items/item-1001 | jq .
```

网关健康应返回 `UP`，商品接口应返回演示商品。业务服务每次启动都会执行 `schema.sql`，建表和种子插入使用存在性判断或忽略重复策略；健康和注册就绪有时间差，暂时失败时先看日志与 Nacos 实例再重试。默认配置下，Nacos `DEFAULT_GROUP` 应显示四个业务服务和网关。网关健康为 `UP` 不代表所有业务服务均已就绪。

商品与订单的远程配置导入默认为 `optional:`，基础交易可不创建远程配置；热更新演示前，按 [配置清单](docs/configuration.md)创建 `dev` 命名空间、两个 YAML 配置及 `SECONDLIGHT` Group。发现分组和配置分组不是同一设置。

### 日常管理

```bash
docker compose logs --tail=100 gateway-service order-service item-service
docker compose stop       # 停止，保留容器与数据
docker compose up -d      # 再次启动
docker compose down      # 移除容器和网络，保留命名数据卷
```

订单和商品状态会持久保存。重复演示时选新商品，或取消待支付订单释放库存，不要删除数据卷。Dockerfile 构建跳过测试，镜像构建成功不能代替测试通过。

<details>
<summary>早期单体的独立运行说明（开发过程对照）</summary>

### 早期单体运行说明

> 本节保留单体阶段的运行、数据库与接口说明，便于对照开发过程。当前根目录 Compose 仅部署微服务。单体需单独连接本地 MySQL 启动，不能与网关同时占用 8080；当前微服务接口以接口文档为准。

Spring Boot 单体工程位于 `monolith/`，实现商品查询、下单和订单取消流程。商品与订单通过 Spring Data JPA 保存到本地 MySQL；自动化测试使用独立的内存 H2 数据库。

#### 环境要求

- Java 25
- Maven：工程自带 Maven Wrapper（`mvnw`），不用另外安装 Maven
- Spring Boot 4.0.8
- MySQL 8.0 或更新版本（本地运行应用时需要）

#### 本地 MySQL 安装与配置

1. 使用 MySQL 官方安装程序安装并启动 MySQL Server 8.0+，同时安装 MySQL 命令行客户端；Windows 可使用 MySQL Installer。
2. 通过管理员账户登录 MySQL 并创建应用数据库和本地账号（将示例密码替换为你自己的密码）：

```sql
CREATE DATABASE secondlight CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER 'secondlight'@'localhost' IDENTIFIED BY 'replace-with-your-password';
GRANT ALL PRIVILEGES ON secondlight.* TO 'secondlight'@'localhost';
```

3. 在启动应用的 Bash 终端设置连接参数：

```bash
export DB_URL='jdbc:mysql://localhost:3306/secondlight?useUnicode=true&characterEncoding=utf8&serverTimezone=UTC'
export DB_USERNAME=secondlight
export DB_PASSWORD='replace-with-your-password'
```

`DB_URL` 默认连接本机 `secondlight` 数据库，用户名默认 `secondlight`，密码默认空；如数据库账号设置了密码，必须设置 `DB_PASSWORD`。不要把真实密码提交到 Git。Hibernate 会在首次启动时创建或更新表，应用启动时会补齐缺失的演示商品。

#### 启动与测试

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

#### 接口地址

启动后可以访问：

| 说明 | 地址 |
|---|---|
| 问候接口 | `GET http://localhost:8080/api/hello` |
| 商品列表 | `GET http://localhost:8080/api/items` |
| 商品详情 | `GET http://localhost:8080/api/items/item-1001` |
| 创建订单 | `POST http://localhost:8080/api/orders` |
| 查询订单列表 | `GET http://localhost:8080/api/orders` |
| 取消订单 | `POST http://localhost:8080/api/orders/{orderId}/cancel` |
| 健康检查 | `GET http://localhost:8080/actuator/health`（返回 `UP`） |

单体应用启动后可以直接验证：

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
order_id='替换为创建订单返回的 id'
curl -i "http://localhost:8080/api/orders/$order_id"
```

运行结果和截图见 [单体持久化记录](docs/homework/week-04/index.md)；数据库表结构见 [数据库设计](docs/database.md)。

</details>

## 测试与验证

### 最小验证流程

完成部署后，在根目录逐个执行：

```bash
curl -fsS http://localhost:8080/actuator/health
bash scripts/auth-test.sh
bash scripts/review-test.sh
```

认证脚本检查登录与认证授权。评价脚本覆盖注册、重复注册、禁止注册管理员、发布随机商品、搜索、属主上下架、下单、订单列表、支付、发货、收货、双方评价与评分统计，还验证未登录、越权、未完成订单评价、重复评价。正常退出或失败时通过 EXIT trap 尝试清理本次测试数据，不占用固定演示商品；需本地 Compose 数据库可访问，异常中断或清理失败时仍可能残留数据。修改密码后可通过 `BUYER_PASSWORD`、`SELLER_PASSWORD` 覆盖脚本默认值。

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

历史结果应以对应阶段记录为依据：[评价服务验收](docs/review-demo.md)记录了双方互评、重复评价和越权验证；[实例扩容记录](docs/homework/week-12/index.md)保存了扩容记录与截图。这些属于对应开发阶段的证据，不能替代当前检出版本的重新验证；脚本中的断言与预期状态码也不代表本次已运行通过。

验收时应记录当前版本、执行命令、实际响应和未覆盖项，分别说明单元测试、镜像构建、容器联调与故障验证结果。项目交付范围为本地课程环境，未进行生产部署或客户验收。

## 接口与文档入口

当前业务接口统一通过网关访问，完整路径、请求字段与 curl 示例见[微服务接口文档](docs/api.md)。商品查询与公开评价无需登录；下单、履约与评价需使用对应参与者的 Token。

| 文档 | 内容 |
| --- | --- |
| [评价服务验收](docs/review-demo.md) | 完整交易与双方评价、权限及重复评价验证 |
| [配置清单](docs/configuration.md) | Nacos 命名空间、Data ID、Group 与热更新 |
| [安全说明](docs/security.md) | JWT、角色与身份传递边界 |
| [消息约定](docs/messaging.md) | 下单事件、队列、消费方式与可靠性限制 |
| [服务通信](docs/service-communication.md) | 服务间通信与发现的阶段性说明 |

### 演示账号

| 用户 ID | 密码 | 角色 |
| --- | --- | --- |
| buyer-1001 | BuyerDemo!2026 | BUYER |
| seller-1001 | SellerDemo!2026 | SELLER |
| seller-1002 | SellerDemo!2026 | SELLER |
| admin-1001 | AdminDemo!2026 | ADMIN |

以上是课程初始化演示账号。`POST /api/users/register` 接收 `userId`、`password`、`role`；`POST /api/users/login` 接收 `userId`、`password`，返回 `accessToken`；受保护接口携带 `Authorization: Bearer <token>`。创建订单只需 `itemId`，买家身份取自 JWT。

## 已知限制与后续计划

当前版本面向本地课程演示：支付仅为状态变更，无前端页面；聊天、实名认证、审核仲裁与信用分联动尚未实现。旧版库存预留接口可直接将商品设为不可售，尚无订单绑定，应在后续移除或收紧访问权限。库存补偿存在进程中断窗口，订单落库与消息发布不具备原子性；内部服务依赖网关传递的身份，必须保持网络隔离。限流计数仅限单个网关实例，列表尚无完整分页。

### 后续演进方向

优先完善库存补偿、事务发件箱、消息幂等与死信处理，缩小跨服务故障窗口；随后完善分页、数据库版本化迁移、自动化门禁和监控。业务上保留聊天议价、实名认证、商品审核与信用分联动方向，根据实际需求逐步落地。真实支付、物流对接与生产高可用不属于本次课程验收范围。

## 课程信息与作业记录

### 课程信息

- 课程：微服务开发与实践
- 姓名：何衍慧
- 学号：2412190203

### 仓库用途

本仓库用于记录微服务课程的全部作业，包括需求分析、单体系统实现、逐步拆分为微服务的过程、测试、部署以及开发文档整理。历史提交与开发记录保留，便于追溯设计决策和验证过程。

### 课程作业记录

开发沿着“先跑通单体交易，再拆分服务和数据，再完善治理及业务闭环”推进。单体与历史文档保留阶段性设计，当前完成边界以源码与本说明中的实现状态为准。

| 阶段 | 作业记录 |
| --- | --- |
| 环境与业务设计 | [环境与仓库](docs/homework/week-01/index.md)、[选题规划](docs/homework/week-02/index.md)、[项目提案](docs/homework/week-03/index.md) |
| 持久化与服务拆分 | [单体持久化](docs/homework/week-04/index.md)、[容器化](docs/homework/week-05/index.md)、[服务拆分](docs/homework/week-06/index.md) |
| 服务发现与访问控制 | [注册发现](docs/homework/week-07/index.md)、[服务通信](docs/homework/week-08/index.md)、[网关与认证](docs/homework/week-09/index.md) |
| 配置、消息与扩容 | [配置管理](docs/homework/week-10/index.md)、[异步消息](docs/homework/week-11/index.md)、[实例扩容](docs/homework/week-12/index.md) |
| 交易闭环与验收 | [微服务接口](docs/api.md)、[评价服务验收](docs/review-demo.md) |

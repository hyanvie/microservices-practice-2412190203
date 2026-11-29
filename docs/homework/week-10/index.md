# 第十周 · 配置管理

## 配置中心

商品服务和订单服务使用现有 Spring Cloud Alibaba BOM 管理 Nacos Config Starter，通过 `spring.config.import` 订阅各自的 YAML。远端配置管理 `com.zjgsu.hyh.service` 的日志级别。脚本通过 Compose 内网查询两个服务的只读 Actuator 日志端点，并同时检查配置值和实际生效值。

### 环境与 Data ID

配置组统一为 `SECONDLIGHT`。在 Nacos 控制台创建命名空间时，显式填写表中的命名空间 ID。Compose 的 `CONFIG_ENV` 默认是 `dev`，同时决定命名空间 ID 和 Data ID 后缀。

| 环境 | 命名空间 ID | 商品服务 Data ID | 订单服务 Data ID |
| --- | --- | --- | --- |
| 开发 | `dev` | `item-service-dev.yaml` | `order-service-dev.yaml` |
| 测试 | `test` | `item-service-test.yaml` | `order-service-test.yaml` |
| 生产 | `prod` | `item-service-prod.yaml` | `order-service-prod.yaml` |

本地开发默认允许缺少远端配置。生产部署使用独立 Nacos 和凭据，设置 `CONFIG_ENV=prod` 与空的 `NACOS_CONFIG_IMPORT_PREFIX`，使配置导入失败时启动报错。配置样例只包含日志级别。Nacos 凭据和 JWT 密钥由本地忽略的 `.env` 注入。

### 运行与验证

1. 在仓库根目录运行 `docker compose up -d nacos`。打开 `http://127.0.0.1:18081`，使用本地 Nacos 账号登录。
2. 在 `dev` 命名空间、`SECONDLIGHT` 组下发布两个 YAML Data ID，内容均使用 [日志配置样例](logging-example.yaml)。
3. 启动服务并检查初始值。脚本依赖 Bash、Docker Compose 和 jq。

   ```bash
   docker compose up -d --build item-service order-service
   bash scripts/config-test.sh WARN WARN
   ```

4. 在控制台将 `item-service-dev.yaml` 的 `WARN` 改为 `ERROR` 并发布。直接运行 `bash scripts/config-test.sh ERROR WARN`，检查商品服务完成热更新且订单服务继续使用自己的配置。验证后将商品级别恢复为 `WARN`。
5. 测试环境可在 `test` 命名空间发布两个对应 Data ID，分别设为 `ERROR`、`WARN`，再执行 `CONFIG_ENV=test docker compose up -d item-service order-service` 和 `CONFIG_ENV=test bash scripts/config-test.sh ERROR WARN`。

参考 [Spring Cloud Alibaba Nacos Config 指南](https://sca.aliyun.com/docs/2025.x/user-guide/nacos/advanced-guide/)。

### 验证结果

在本地 Compose 实测，开发环境首次读取的日志级别为商品 `WARN`、订单 `WARN`。仅发布商品配置后，商品刷新为 `ERROR`，订单仍为 `WARN`，商品容器 ID 保持一致。切换到测试环境，两项分别读取到 `ERROR`、`WARN`。生产环境记录了配置约定，未部署。

![Ubuntu 终端验证初始日志级别](screenshots/01-config-center-initial-load.png)

![Ubuntu 终端验证商品服务热更新](screenshots/02-config-center-hot-refresh.png)

## 多环境配置

本地开发使用 `dev` 命名空间，自动测试或演示使用 `test` 命名空间。
商品和订单服务都通过 `CONFIG_ENV` 选择命名空间和 Data ID 后缀，配置组为 `SECONDLIGHT`。
在 Nacos 控制台为两个环境各发布两份 YAML。每份配置的 Data ID、Group 和用途见[配置清单](../../configuration.md)。

在仓库根目录运行以下命令，切换到测试环境并检查两个容器的命名空间和生效日志级别。

```bash
CONFIG_ENV=test docker compose up -d --no-build item-service order-service
docker compose exec -T item-service printenv NACOS_CONFIG_NAMESPACE
docker compose exec -T order-service printenv NACOS_CONFIG_NAMESPACE
bash scripts/config-test.sh ERROR WARN
```

本地验证时，两个服务的命名空间均为 `test`，商品服务的日志级别为 `ERROR`，订单服务为 `WARN`。
需要切回本地开发时，运行 `CONFIG_ENV=dev docker compose up -d --no-build item-service order-service`。

![终端验证两个服务的 test 命名空间和日志级别](screenshots/03-multi-env-test-verification.png)

## 动态配置验证

商品和订单服务通过 `spring.config.import` 导入 Nacos 配置，`refreshEnabled=true` 使服务能够接收配置变更。
本次修改商品服务的 `logging.level.com.zjgsu.hyh.service`，并以订单服务作为对照。
脚本查询只读 Actuator 端点，检查配置级别和生效级别，同时输出容器 ID、启动时间和镜像 ID。

在仓库根目录切到开发环境。在 Nacos 的 `dev` 命名空间、`SECONDLIGHT` 组下确认两个服务的日志级别均为 `WARN`，再执行初始检查。

```bash
CONFIG_ENV=dev docker compose up -d --no-build item-service order-service
bash scripts/config-test.sh WARN WARN
```

在控制台仅将 `item-service-dev.yaml` 的日志级别改为 `ERROR` 并发布，然后直接运行验证脚本。

```bash
bash scripts/config-test.sh ERROR WARN
```

本地实测商品服务的配置级别和生效级别都从 `WARN` 变为 `ERROR`，订单服务保持 `WARN`。
两次检查中，两个服务的容器 ID、启动时间和镜像 ID 均一致，证明配置修改无需重新打包或重启。
验证结束后，可将商品日志级别发布回 `WARN`。

![发布前：商品和订单服务均为 WARN](screenshots/04-dynamic-config-before.png)

![发布后：商品服务为 ERROR，订单服务仍为 WARN](screenshots/05-dynamic-config-after.png)

## 安全配置

Compose 从仓库根目录读取本地 `.env`，通过环境变量传递 Nacos 认证信息及 JWT 密钥。
版本库提供包含占位值的[环境变量模板](../../../.env.example)，本地设置方法见 [README](../../../README.md)。
微服务 Compose 中的数据库默认密码仅用于课程演示。

在仓库根目录运行以下命令检查配置和 Git 跟踪状态。

```bash
docker compose config --quiet
docker compose --env-file .env.example config --quiet
git check-ignore -v .env
git ls-files -- .env .env.example
```

本地配置和模板均通过 Compose 解析检查。`.env` 命中忽略规则，Git 跟踪列表仅输出 `.env.example`。

# Nacos 配置清单

商品服务和订单服务使用 `CONFIG_ENV` 同时选择配置命名空间和 Data ID 后缀。创建命名空间时需显式填写对应的命名空间 ID。

| 环境 | 命名空间 ID | Data ID | Group | 用途 | 验证初值 |
| --- | --- | --- | --- | --- | --- |
| 本地开发 | `dev` | `item-service-dev.yaml` | `SECONDLIGHT` | 商品服务日志级别，演示热更新 | `WARN` |
| 本地开发 | `dev` | `order-service-dev.yaml` | `SECONDLIGHT` | 订单服务日志级别，作为独立配置对照 | `WARN` |
| 自动测试或演示 | `test` | `item-service-test.yaml` | `SECONDLIGHT` | 商品服务日志级别，验证环境切换 | `ERROR` |
| 自动测试或演示 | `test` | `order-service-test.yaml` | `SECONDLIGHT` | 订单服务日志级别 | `WARN` |
| 生产约定 | `prod` | `item-service-prod.yaml` | `SECONDLIGHT` | 生产商品服务日志级别，供部署时配置 | 待部署确定 |
| 生产约定 | `prod` | `order-service-prod.yaml` | `SECONDLIGHT` | 生产订单服务日志级别，供部署时配置 | 待部署确定 |

配置格式为 YAML，使用[日志配置样例](homework/week-10/logging-example.yaml)，按表调整 `logging.level.com.zjgsu.hyh.service`。服务发现使用独立的 `NACOS_GROUP` 设置，默认 `DEFAULT_GROUP`。操作命令见[第十周作业记录](homework/week-10/index.md)。

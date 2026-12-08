# cimiteam-controller

Cimi Teams 的 Java 侧，是一个模块化单体。架构说明见 [backend-java-imple.md](../docs/architecture/java/backend-java-imple.md)。

## 环境

- JDK 17
- 运行集成测试和本地启动需要 Docker（OrbStack 或 Docker Desktop 均可）

## 常用命令

```bash
./mvnw verify -DskipITs          # 格式检查、单元测试、架构测试
./mvnw verify                    # 额外用 Testcontainers 跑 teams-it
./mvnw spotless:apply            # 格式化代码

docker compose up -d             # 本地启动 PostgreSQL 16、Redis 7、Kafka
./mvnw -pl teams-app -am spring-boot:run -Dspring-boot.run.profiles=local
```

## 模块

| 模块 | 内容 |
|---|---|
| `teams-contracts` | 由仓库根目录 `contracts/proto` 生成的 gRPC 代码，不要复制 proto 文件 |
| `teams-platform/platform-*` | 没有业务语义的平台基础能力，只能依赖 `platform-core` 和少数指定的 platform 模块 |
| `teams-app` | 唯一的 Spring Boot 应用。`com.cimi.teams.<module>` 下每个包是一个 Spring Modulith 业务模块 |
| `teams-it` | 端到端测试，文件名以 `*IT` 结尾，由 failsafe 执行 |

## 运行角色

`teams.roles`（环境变量 `TEAMS_ROLES`）可取 `gateway`、`api`、`core`、`intelligence`、`scheduler`，多个用逗号分隔，也可以写 `all`，默认就是 `all`。入站组件用 `@ConditionalOnTeamsRole` 标注所属角色。

## 边界规则

- `ModularityTest` 用 `ApplicationModules.verify()` 检查。业务模块之间只能访问对方的根包，也就是 `api`；访问内部包会导致构建失败。
- `ArchitectureTest` 检查 `..domain..` 包，不允许依赖 Spring、MyBatis-Plus 或 Kafka。

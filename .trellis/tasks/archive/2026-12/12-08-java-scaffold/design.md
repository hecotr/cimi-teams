# Design：cimiteam-controller 工程骨架

## 1. 模块结构

```text
cimiteam-controller/
├── pom.xml                        父 POM：BOM 导入、版本属性、pluginManagement、Spotless
├── mvnw / .mvn/wrapper
├── docker-compose.yml             PostgreSQL 16、Redis 7、Kafka（KRaft 模式）
├── teams-contracts/               protobuf-maven-plugin 编译 ../../contracts/proto
├── teams-platform/                聚合 POM
│   ├── platform-core/             纯 Java（只依赖 Lombok），不依赖 Spring
│   ├── platform-web/              webmvc、validation、springdoc
│   ├── platform-data/             MyBatis-Plus、PostgreSQL、Flyway
│   ├── platform-messaging/        Kafka、Modulith 事件（依赖 platform-data）
│   ├── platform-security/         Security、OAuth2 Resource Server
│   ├── platform-statemachine/     纯 Java
│   ├── platform-scheduler/        db-scheduler、ShedLock、Redisson（依赖 platform-data）
│   ├── platform-expression/       cel-java
│   └── platform-observability/    actuator、Prometheus、OpenTelemetry、logstash encoder
├── teams-app/                     Spring Boot 应用，com.cimi.teams.*
└── teams-it/                      Testcontainers 端到端测试，用 failsafe 跑 *IT
```

依赖方向：teams-app 依赖全部 platform 模块和 teams-contracts。teams-it 依赖 teams-app。各 platform 模块之间只能依赖 platform-core，加上表中括号注明的依赖。

## 2. 版本（2026-12-08 在 Maven Central 实测）

| 项 | 版本 | 管理方式 |
|---|---|---|
| Spring Boot | 4.2.0 | 作为 parent，内含 gRPC、Kafka、Flyway、Testcontainers 等版本 |
| Spring Modulith | 2.2.0 | BOM |
| Spring AI | 2.1.0 | BOM。一期只用 `spring-ai-starter-mcp-server-webmvc` |
| MyBatis-Plus | 3.5.19 | BOM，用 `mybatis-plus-spring-boot4-starter` 和 `mybatis-plus-jsqlparser` |
| Redisson | 4.8.0 | 属性 |
| db-scheduler | 17.3.0 | 属性 |
| ShedLock | 7.12.0 | BOM |
| cel-java | 0.15.0 | 属性 |
| Resilience4j | 2.4.0 | BOM |
| MapStruct | 1.6.3 | 属性（1.7 仍是 Beta） |
| Lombok | 1.18.48 | 属性，并用 lombok-mapstruct-binding 0.2.0 处理和 MapStruct 的顺序 |
| springdoc | 3.2.1 | 属性 |
| logstash-logback-encoder | 9.0 | 属性 |
| ArchUnit | 1.5.1 | 属性 |
| WireMock | 3.13.2（wiremock-jetty12） | 属性。4.x 仍是 beta |
| protobuf-maven-plugin（ascopes） | 5.1.13 | 插件。protoc 和 grpc-java 版本跟随 Boot 的管理版本 |
| Spotless | 3.12.0 | 插件，使用 google-java-format |

gRPC 使用 Boot 4.2 内置的 `spring-boot-starter-grpc-server`，不单独导入 Spring gRPC 的 BOM。

## 3. 运行角色

`com.cimi.teams.bootstrap` 包含以下几部分：
- `TeamsRole` 枚举，取值为 GATEWAY、API、CORE、INTELLIGENCE、SCHEDULER
- `TeamsProperties`（`@ConfigurationProperties("teams")`），其中 `roles: Set<String>` 默认为 `all`
- `@ConditionalOnTeamsRole(TeamsRole.X)`：当前角色集合包含 X，或者配置为 `all` 时生效

角色解析只在 `TeamsRoleCondition` 中做一次。各入站组件只需要标注注解，不再自己判断角色。

## 4. 业务模块包

`backend-java-imple.md` 6.1 中的 27 个模块各对应一个 `com.cimi.teams.<module>` 包，每个包里放一个 `package-info.java`，标注 `@ApplicationModule(displayName = ...)`。包里暂时没有类，内部的分层子包等第一个用例时再建。

## 5. 数据库

- 迁移脚本放在 teams-app 的 `classpath:db/migration`
- `V1__platform_framework_tables.sql` 只建框架官方表：`scheduled_tasks`（db-scheduler）、`shedlock`、`event_publication`（Modulith JDBC）
- `outbox_event`、`inbox_record`、`idempotency_record` 这三张表属于平台能力，跟随 M1.1 的平台模块任务一起导入
- Modulith 事件表关闭自动建表（`spring.modulith.events.jdbc.schema-initialization.enabled=false`），统一由 Flyway 管理

## 6. 配置

- `application.yml`：放公共配置，敏感值全部用 `${ENV:default}` 占位
- `application-local.yml`：连接 docker-compose 起的依赖
- Security：放行 `/actuator/health/**`，其他请求一律要求 JWT。JWT 的 jwk-set-uri 由环境变量提供，JwtDecoder 采用懒加载，启动时不会访问 IdP
- 端口：HTTP 8080，gRPC 9090，MCP 复用 HTTP 端口

## 7. 测试分层

| 测试 | 位置 | 是否需要 Docker |
|---|---|---|
| `ModularityTest`：`ApplicationModules.verify()` | teams-app | 否 |
| `ArchitectureTest`：ArchUnit 检查 `..domain..` 不依赖 `org.springframework..` | teams-app | 否 |
| `TeamsRoleConditionTest`：角色条件的行为 | teams-app | 否 |
| `ApplicationStartupIT`：用 Testcontainers 拉起 PG、Redis、Kafka，检查 health 为 UP | teams-it | 是 |

## 8. 风险与回退

- 如果 Redisson、db-scheduler、ShedLock 对 Boot 4.2 自动配置不兼容，就排除对应的自动配置，在 platform 模块里手写 `@Configuration`
- 如果 MCP Server 和 webmvc 的自动配置冲突，就在一期先关闭 MCP 的自动配置，并在 implement.md 中记录

## 9. 搭建中的实测结论（2026-12-08）

- Spring Boot 4.2 自带 `spring-boot-starter-grpc-server`。protoc、grpc-java 和 protobuf-maven-plugin 的版本都由 Boot 管理，用到的属性是 `protobuf-java.version` 和 `grpc-java.version`
- `resilience4j-bom` 2.4.0 里没有 `resilience4j-spring-boot4`，所以在父 POM 中单独声明它的版本
- teams-app 的 spring-boot-maven-plugin 设置了 `classifier=exec`，这样主 jar 仍是普通 jar，teams-it 可以依赖它；可执行 jar 是 `teams-app-*-exec.jar`
- **WireMock 3.x（jetty12）会把 `json-schema-validator` 拉回 1.5.9，导致 MCP SDK 启动失败，报 `NoClassDefFoundError: com/networknt/schema/dialect/Dialects`。** 所以 teams-it 暂时不引 WireMock。以后真要引入时，需要排除它自带的 validator，并验证 MCP 仍能启动
- db-scheduler 17.3.0 在 Boot 4 下会因为引用 Boot 3 的 `@AutoConfigureAfter` 打出 introspect 告警，但 Scheduler 能正常创建。等它发布适配 Boot 4 的版本再升级
- springdoc 默认关闭，只在 `local` profile 开启。对应的路径在 Security 中放行，其他环境下访问这些路径返回 404
- gRPC Server 目前没有注册任何服务，等第一个 `BindableService` 出现后再验证 9090 端口

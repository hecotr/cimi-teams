# cimiteam-controller Java 工程骨架搭建

## Goal

在仓库根目录 `cimiteam-controller/` 下搭建 Java 侧模块化单体的 Maven 多模块骨架。骨架要可构建、可启动、模块边界可校验，不含业务代码。它是一期 M1.1「地基」的第一个交付物，后续平台基础模块和业务模块都在这个骨架上开发。

## Source

- `docs/architecture/java/backend-java-imple.md`：第 3～7 章（架构风格、技术选型、工程结构、模块划分、平台基础模块）
- `docs/architecture/java/phase1-db-schema.md`：第 17 章平台基础表
- `contracts/proto`：Worker 和 Java 之间的 gRPC 契约

## Confirmed Decisions（2026-12-08 与用户确认）

- JDK 17，Spring Boot 4.2.0，Maven 多模块，带 mvnw
- 模块按 `backend-java-imple.md` 5.1 全拆：`teams-contracts`、`teams-platform` 下的 9 个 platform 子模块、`teams-app`、`teams-it`
- 引入 Lombok
- 一期引入的依赖见 design.md。暂缓引入的有 Spring AI 模型 ChatClient、pgvector、S3 SDK、SpotBugs、Error Prone、Sonar、Jib
- 本机用 Homebrew 的 openjdk@17 和 Maven 验证构建

## Requirements

- R1：`cimiteam-controller/` 是 Java 工程根目录，父 POM 统一管理所有依赖和插件的版本
- R2：`teams-contracts` 从仓库根目录的 `contracts/proto` 生成 Java 代码，不复制 proto 文件
- R3：9 个 platform 子模块各自只声明自己需要的依赖，相互之间只依赖 `platform-core`，以及确有需要的其他 platform 模块
- R4：`teams-app` 是唯一的 Spring Boot 应用。`backend-java-imple.md` 6.1 中的每个业务模块都是一个 Modulith 顶层包
- R5：支持 `teams.roles` 运行角色配置，取值为 `gateway`、`api`、`core`、`intelligence`、`scheduler`、`all`，默认 `all`
- R6：Flyway 的 baseline 只建框架自带的基础表：`scheduled_tasks`、`shedlock`、`event_publication`
- R7：本地提供 docker-compose，包含 PostgreSQL 16、Redis 7、Kafka（KRaft 模式）
- R8：架构测试至少包括 Modulith `verify()`，以及一条 ArchUnit 规则：domain 包不依赖 Spring

## Acceptance Criteria

- [x] `./mvnw -q verify -DskipITs` 在本机 JDK 17 下通过，其中包含 Spotless check、单元测试和架构测试
- [x] `teams-contracts` 生成了 worker.proto 的 Java 类和 gRPC stub，并且能编译
- [x] `teams-it` 中的上下文启动测试用 Testcontainers 拉起 PG、Redis、Kafka，`/actuator/health` 返回 UP。这一项需要 Docker 守护进程，Docker 不可用时记录为未验证
- [x] 用 docker-compose 起依赖后，以 `local` profile 启动应用，health 返回 UP。这一项同样依赖 Docker
- [x] 不包含任何业务代码，也不包含占位用的伪实现

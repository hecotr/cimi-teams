# Cimi Teams 后端（Java）技术架构设计

> **文档定位**：定义 Cimi Teams 后端 Java 侧的整体技术架构，包括基础技术选型、模块化单体的工程结构、基础模块、IM 多人多 Agent 通信机制、数据与一致性、安全、部署及研发规范。供团队评审后作为编码基线。\
> 日期：2026-12-06\
> 状态：**草案待评审**。标注「建议」「待验证」的条目需团队确认。\
> 依据：[《Cimi Teams 技术架构设计》](../design.md)（逻辑架构与 ADR）、[《产品蓝图及规划》](../../product/blueprint.md)\
> 配套文档：[《Java 应用侧功能清单》](backend-java-features.md)（按模块列出全部功能）、[《Agent 接入设计：opencode + ACP》](agent-access-opencode-acp.md)（首期执行提供方）、[《Java 侧分期排期计划》](java-delivery-plan.md)（三期功能、时间节点与验收清单）\
> 与 [backend-implementation.md](../backend-implementation.md) 的关系：那份文档只讲跨语言分层与契约。本文专门展开 Java 侧。Dispatch Worker 用 Go 还是 TS 暂不在本文讨论，只定义 Java 与它之间的契约。

---

## 目录

0. [结论摘要](#j00)
1. [第一性原理：Java 侧负责什么](#j01)
2. [系统上下文](#j02)
3. [架构风格：模块化单体](#j03)
4. [基础技术选型](#j04)
5. [工程结构与分层规范](#j05)
6. [业务模块划分](#j06)
7. [平台基础模块](#j07)
8. [IM 多人多 Agent 通信机制](#j08)
9. [多 Agent 协作链路与 Worker 契约](#j09)
10. [数据架构](#j10)
11. [一致性与可靠性](#j11)
12. [安全架构](#j12)
13. [接口规范](#j13)
14. [可观测性](#j14)
15. [部署架构](#j15)
16. [非功能目标（建议）](#j16)
17. [研发规范与质量门禁](#j17)
18. [演进路线与待决事项](#j18)

---

<a id="j00"></a>
## 0. 结论摘要

| 维度 | 结论 |
|---|---|
| 语言与运行时 | **Java 21 LTS**，默认启用虚拟线程 |
| 应用框架 | **Spring Boot 4.x**（Spring Framework 7）【已确认】 |
| 架构风格 | **模块化单体（Modular Monolith）**：一个代码仓、一个可部署制品，按业务限界上下文划分模块，用 Spring Modulith 和 ArchUnit 强制模块边界 |
| 部署形态 | 一个镜像，通过 `teams.roles` 切换运行角色（`gateway` / `api` / `core` / `intelligence` / `scheduler`），可以合并部署，也可以按负载分组扩容 |
| 权威数据 | **PostgreSQL 16+**【已确认】。Java 是协作事实唯一的权威写入方 |
| 事件 | 业务表与 Transactional Outbox 同事务写入，Relay 投递到 **Kafka**【已确认】。消费端用 Inbox 去重 |
| 缓存与协调 | **Redis 7**（Redisson）：在线状态、连接路由、限流、短租约、跨实例推送扇出。全部为非权威数据 |
| IM 实时通道 | Spring WebSocket + 自定义 JSON 帧协议，跨实例扇出走 Redis Pub/Sub。**以「持久化消息 + 会话内 seq + 每成员游标」为真相，推送只用于加速** |
| Agent 接入 | 对 Agent 暴露 **Teams MCP Server**（Spring AI 2.x MCP Server）。对 Dispatch Worker 暴露 **gRPC** 契约 |
| 执行提供方 | 抽象为 Agent Provider。**首期为 opencode，通过 ACP（Agent Client Protocol）接入**；Cimi Harness 作为后续提供方。详见 [agent-access-opencode-acp.md](agent-access-opencode-acp.md) |
| 流式输出 | **首版支持 Agent 逐字流式输出**【已确认】，走 IM 临时通道，Turn 结束后落为正式消息 |
| 对前端（Vue） | REST（OpenAPI 3）+ WebSocket |
| 可观测 | Micrometer + OpenTelemetry + Prometheus，日志用 JSON 并带 traceId |

核心原则只有一条：**协作事实由 Java 权威持有，执行事实由 Worker 和 Harness 持有，跨边界只走契约。**

---

<a id="j01"></a>
## 1. 第一性原理：Java 侧负责什么

### 1.1 判定标准

划分职责时只问一个问题：**这个事实由谁做最终判定，谁对它的一致性负责？**

> 多成员、多任务、人和 Agent 都能看到，并且需要跨会话强一致、事务和审计的**协作事实**，归 Java。\
> 某一次对 Harness 的执行调用，由一方独占推进的**执行事实**，归 Worker 或 Harness。

### 1.2 Java 持有的权威事实

| 类别 | 内容 |
|---|---|
| 组织事实 | 项目、Team、Member、Role、Collaboration Definition 及其版本、Team Session、运行快照 |
| 通信事实 | 会话（群组/任务线程）、消息原文、结构化 @、引用、会话内顺序（seq）、可见受众、已读游标 |
| 工作事实 | 根任务、子任务动态图、依赖、认领、状态机、阶段、验收记录、返工轮次 |
| 规则与门禁 | Policy、Hook、事件订阅、Guard 预算与因果链、审批 |
| 身份与授权 | Execution Context、Resource Grant、个人委托、撤权 |
| 产物事实 | Workspace 元数据、Artifact 版本、发布记录、验收绑定 |
| 待办事实 | Agent Member Mailbox、真人待办（Human Todo） |
| 治理事实 | 审计日志、预算消耗账本、路由决策记录 |

### 1.3 Java 不持有的事实

| 事实 | 权威方 | Java 的处理方式 |
|---|---|---|
| Activation 执行生命周期（Claimed → Submitted → Running → Terminal） | Dispatch Worker | 通过回调或事件保存一份**只读投影**，用于 UI 和 Fast Path 查询进度 |
| Harness Session/Turn、模型调用和工具调用明细 | Harness | 只保存关联 ID，排查时下钻到 Harness |
| 正式文件内容与版本存储 | 文件管理 / S3 | 只保存引用、hash 和验收绑定 |
| 外部系统数据 | 外部系统和连接器网关 | 只保存引用和授权关系 |

### 1.4 Java 对外的四类角色

1. **人的入口**：Vue 前端调用的 REST API 与 IM 长连接。
2. **Agent 的入口**：Teams MCP Server。Agent 在 Turn 中通过 MCP Tools 发言、建任务、提交产物、请求审批。
3. **执行层的上游**：通过 gRPC 和事件，把 Mailbox 待办交给 Worker 消费，并接收执行回写。
4. **业务系统的下游**：Cimi Pack 委托、查询、控制，以及业务验收回传。

---

<a id="j02"></a>
## 2. 系统上下文

```mermaid
flowchart TB
    subgraph Client[客户端]
        WEB[Vue Web / 桌面端]
        PACK[Cimi Pack]
    end
    subgraph Java["Cimi Teams · Java 模块化单体"]
        GW[IM Gateway · WebSocket]
        API[REST API / Open API]
        MCP[Teams MCP Server]
        CORE[协作核心 · 组织/会话/消息/任务/规则/授权/产物]
        INT[智能层 · Router / Fast Responder / Context]
        SCH[调度层 · 定时器 / Outbox Relay / 对账]
    end
    subgraph Exec[执行层]
        WK[Dispatch Worker · Go/TS 待定]
        HG[Harness Gateway / Runtime]
    end
    subgraph Infra[基础设施]
        PG[(PostgreSQL)]
        RD[(Redis)]
        MQ[[Kafka]]
        FS[(共享文件系统)]
        FM[文件管理 / S3]
        AIG[AI 网关]
        IAM[企业 SSO / IAM]
        OTEL[OTel / Prometheus]
    end
    WEB <-->|REST + WS| API
    WEB <-->|WS| GW
    PACK <-->|REST + Webhook/事件| API
    API --> CORE
    GW --> CORE
    MCP --> CORE
    CORE --> INT
    CORE --> PG
    SCH --> PG
    SCH --> MQ
    MQ --> WK
    WK <-->|gRPC| CORE
    WK <--> HG
    HG -->|MCP Tools 调用| MCP
    INT --> AIG
    CORE --> FM
    CORE -.-> FS
    GW <--> RD
    API --> IAM
    Java -.-> OTEL
```

**关键约束**：Worker 不连 PostgreSQL，所有写入都经过 Java 的 gRPC 接口，或者由 Agent 通过 MCP 写入。Harness 中的 Agent 不直接访问 Teams 数据库，只能调用经过授权的 MCP Tools。

---

<a id="j03"></a>
## 3. 架构风格：模块化单体

### 3.1 为什么选单体

| 考量 | 说明 |
|---|---|
| 一致性需求 | 消息落库、Router 决策、Mailbox 写入、任务状态变更、Outbox 事件，大量操作需要**同一本地事务**。拆成微服务会引入分布式事务或 Saga，复杂度显著上升 |
| 团队规模 | 首期研发人数有限，单体的调试、发布和联调成本最低 |
| 领域还在变化 | 边界还在演进，过早拆服务会把错误边界固化成网络接口 |
| 扩展需求 | `design.md` 18.1 要求按负载分别扩容。通过「同一制品、多运行角色」可以满足，不需要拆代码 |

### 3.2 为什么必须模块化

单体最大的风险是退化成「大泥球」。约束如下：

- 每个业务模块是一个 **Spring Modulith 应用模块**（顶层包）。对外只暴露 `api` 包（接口、DTO、领域事件），其余为内部实现。
- **模块之间禁止直接访问对方的表或 Repository**：只能调用对方 `api` 包中的接口，或者监听对方发布的领域事件。
- 每个模块独占自己的表（表名前缀区分），跨模块不做 JOIN。读模型需要聚合时，由查询模块（`query`）维护投影。
- CI 中运行 `ApplicationModules.verify()` 与 ArchUnit 规则，违反边界即构建失败。

满足这些约束后，任何一个模块将来都可以低成本拆成独立服务：把进程内调用换成 RPC，把进程内事件换成 MQ 事件即可。

### 3.3 运行角色

同一个 Jar 或镜像，通过配置 `teams.roles` 决定启用哪些入站组件，业务模块代码不受影响：

| 角色 | 启用的入站组件 | 扩容依据 | 对应 design.md 单元 |
|---|---|---|---|
| `gateway` | WebSocket 端点、连接管理、推送扇出订阅 | 在线连接数 | API Service（长连接部分） |
| `api` | REST、Open API、MCP Server、gRPC Server | QPS | API Service |
| `core` | MQ 消费者（事件订阅匹配、Hook 异步执行、Pack 回调） | 事件吞吐 | Collaboration Service |
| `intelligence` | Router 与 Fast Responder 的消费者、上下文摘要任务（独立线程池与限流） | 模型调用量 | Intelligence Service |
| `scheduler` | Outbox Relay、持久化定时器、对账、清理 | 积压（单活或分片） | Dispatch Worker 中的 Relay 与对账部分 |

- 开发和测试环境用 `teams.roles=all` 单进程运行。
- 生产环境建议至少分成三组：`gateway`、`api+core`、`intelligence+scheduler`。规模扩大后再细分。
- 各角色都**无本地权威状态**，可以随意扩缩容。`scheduler` 中需要单点执行的任务用 ShedLock 或数据库租约保证互斥。

---

<a id="j04"></a>
## 4. 基础技术选型

> 版本号在立项时锁定到具体 patch 版本，写入 BOM，并以公司制品库可用版本为准。

### 4.1 运行时与框架

| 类别 | 选型 | 用途与理由 | 备选 |
|---|---|---|---|
| JDK | **Java 21 LTS**（Temurin / 公司 JDK） | 虚拟线程、record、sealed、pattern matching | — |
| 应用框架 | **Spring Boot 4.x**【已确认】 | 生态成熟，团队熟悉 | — |
| 模块化 | **Spring Modulith 2.x** | 校验模块边界、进程内事件、Event Publication Registry、生成模块文档 | 纯 ArchUnit |
| Web | Spring MVC + 虚拟线程 | 阻塞式写法简单，虚拟线程解决并发问题，不需要 WebFlux | WebFlux（仅在网关压测不达标时考虑） |
| WebSocket | Spring WebSocket（原生 WebSocket，不用 STOMP） | 帧协议自定义，可控性强 | Netty 自建（连接规模 > 10 万/实例时） |
| RPC | **grpc-java + Spring gRPC** | 与 Worker 的强类型契约，支持流式 | — |
| MCP | **Spring AI 2.x MCP Server**（基于 MCP Java SDK） | 对 Agent 暴露 Teams Tools，使用 Streamable HTTP 传输 | 直接用 MCP Java SDK |
| 模型调用 | **Spring AI 2.x** ChatClient（接 OpenAI 兼容的 AI 网关） | Router、Fast Path、摘要。说明：Spring AI 1.x 对应 Boot 3.4/3.5，Spring AI 2.x 对应 Boot 4.x，选 Boot 4 时须用 2.x | 直接用 RestClient |
| 校验 | Jakarta Validation | 入参校验 | — |
| 对象映射 | MapStruct | DTO 与领域对象转换 | — |
| JSON | Jackson 3（随 Boot 4） | — | — |

### 4.2 数据与中间件

| 类别 | 选型 | 用途与理由 | 备选 |
|---|---|---|---|
| 关系数据库 | **PostgreSQL 16+**【已确认】 | 事务、唯一约束、`SELECT … FOR UPDATE SKIP LOCKED`（用于 Mailbox 领取）、JSONB、分区表、全文检索、pgvector | MySQL 8.0+（需要接受部分能力降级） |
| ORM | **MyBatis-Plus**（写模型用 Mapper，复杂查询手写 SQL） | 团队熟悉，SQL 可控，乐观锁插件 `@Version` | Spring Data JPA |
| 数据库迁移 | **Flyway** | 版本化 DDL | Liquibase |
| 连接池 | HikariCP | — | — |
| 缓存 / 协调 | **Redis 7 + Redisson** | 在线状态、连接路由、限流、短租约、Pub/Sub 扇出 | — |
| 本地缓存 | Caffeine | 字典、配置、权限快照（短 TTL） | — |
| 消息队列 | **Kafka**【已确认】（按聚合 key 分区） | 可靠投递、分区内有序、消费组、重放 | — |
| 持久化定时器 | **db-scheduler**（基于 PostgreSQL） | 待办逾期、订阅过期、Hook 超时、聚合窗口，数据可靠且可恢复 | Quartz JDBC |
| 单活任务 | ShedLock | Relay 和对账分片互斥 | — |
| 表达式 | **CEL（cel-java）** | 订阅过滤、Hook 条件、Policy 条件。沙箱执行，不能调用任意代码 | 禁止使用 SpEL 和脚本引擎执行用户输入的条件 |
| 检索 | PostgreSQL 全文检索 + pgvector | 消息与产物检索、上下文召回 | OpenSearch（数据量上来后） |
| 对象存储 | 复用文件管理服务；必要时用 AWS SDK v2 直连 S3 | — | — |

### 4.3 安全、可靠性与可观测

| 类别 | 选型 | 用途 |
|---|---|---|
| 认证 | Spring Security + OAuth2 Resource Server（JWT） | 对接企业 SSO / IAM |
| 授权 | 自研 `PermissionEvaluator` + 方法注解 + CEL 策略 | RBAC + 资源级 ABAC + Resource Grant |
| 服务间认证 | mTLS 或服务 JWT | Worker、Pack、Harness 调用 Java |
| 弹性 | Resilience4j | 熔断、重试、限流、舱壁（AI 网关、Harness、Pack 调用） |
| 指标 | Micrometer + Prometheus | — |
| 链路 | Micrometer Tracing + OpenTelemetry | 跨 Pack、Teams、Worker、Harness 传递 Trace |
| 日志 | Logback + JSON Encoder + MDC | traceId、userId、teamId、sessionId |
| 密钥 | 公司 KMS / Vault | 数据库与中间件凭证、签名密钥 |

### 4.4 构建、测试与交付

| 类别 | 选型 |
|---|---|
| 构建 | **Maven** 多模块 + 内部 BOM（备选 Gradle Kotlin DSL） |
| 代码风格 | Spotless（google-java-format）+ Checkstyle |
| 静态分析 | SpotBugs、Error Prone（可选）、SonarQube |
| 单元测试 | JUnit 5 + AssertJ + Mockito |
| 集成测试 | **Testcontainers**（PostgreSQL / Kafka / Redis）、WireMock、Awaitility |
| 架构测试 | Spring Modulith `verify()` + ArchUnit |
| 契约测试 | Protobuf（buf lint / breaking）、OpenAPI diff |
| 镜像 | Jib 或多阶段 Dockerfile。基础镜像用公司 JRE 21 |
| 文档 | springdoc-openapi，Spring Modulith 生成模块图 |

### 4.5 明确不用的技术

| 不用 | 原因 |
|---|---|
| 完整 Event Sourcing / Axon | `design.md` ADR 已确认首版不采用，当前状态加 Outbox 足够 |
| Spring Statemachine | 太重，持久化复杂。自研轻量状态机（转换表 + 守卫 + 乐观锁）更透明 |
| 通用 BPM 引擎（Flowable/Camunda） | 协作是动态任务图加策略，不是固定流程。产品已明确不先建 BPM |
| STOMP / 第三方 IM 中间件 | 消息权威必须落在 Teams 库中，第三方 IM 会造成两份消息事实 |
| 分布式事务（Seata 等） | 单体内用本地事务，跨系统用 Outbox 加对账 |
| 微服务注册中心 / 网关全家桶 | 单体不需要。统一入口复用公司 API 网关 / Ingress |

---

<a id="j05"></a>
## 5. 工程结构与分层规范

### 5.1 仓库结构（Maven 多模块）

```text
cimi-teams-server/
├── pom.xml                          # 父 POM + 依赖版本 BOM
├── teams-contracts/                 # 对外契约（独立发布）
│   ├── proto/                       # gRPC：Worker ↔ Java、Harness 回调
│   ├── openapi/                     # REST：前端 / Pack
│   └── events/                      # 事件 Schema（JSON Schema / Avro）
├── teams-platform/                  # 平台基础模块（无业务语义）
│   ├── platform-core/               # ID、错误码、Result、时间、上下文
│   ├── platform-web/                # 统一响应、异常处理、幂等过滤器、分页
│   ├── platform-data/               # MyBatis 配置、乐观锁、审计字段、分区维护
│   ├── platform-messaging/          # Outbox、Inbox、Relay、MQ 抽象
│   ├── platform-security/           # 认证、权限评估、执行令牌
│   ├── platform-statemachine/       # 轻量状态机框架
│   ├── platform-scheduler/          # 持久化定时器封装
│   ├── platform-expression/         # CEL 沙箱
│   └── platform-observability/      # Trace、Metric、日志约定
├── teams-app/                       # 唯一可部署应用（Spring Boot）
│   └── src/main/java/com/cimi/teams/
│       ├── TeamsApplication.java
│       ├── iam/          org/        definition/   session/
│       ├── im/           router/     mailbox/      task/
│       ├── engine/       event/      hook/         guard/
│       ├── approval/     grant/      workspace/    context/
│       ├── fastpath/     notification/ search/     audit/
│       ├── budget/       integration/ (pack, harness, filemgr, agenthub)
│       ├── query/        admin/      ops/
│       └── bootstrap/    # 角色装配、全局配置
└── teams-it/                        # 端到端集成测试
```

### 5.2 模块内部分层（六边形架构）

每个业务模块内部统一采用以下包结构：

```text
task/
├── api/              # 对其他模块公开：TaskFacade 接口、DTO、领域事件（record）
├── application/      # 用例编排：命令处理、事务边界、权限检查、发布事件
├── domain/           # 聚合、实体、值对象、领域服务、状态机定义（不依赖 Spring）
├── infrastructure/   # Mapper、外部适配器、MQ 消费者
└── adapter/          # 入站：REST Controller、MCP Tool、gRPC Service
```

| 规则 | 说明 |
|---|---|
| domain 不依赖框架 | 纯 Java，可以直接单元测试 |
| 事务只在 application 层开启 | 一个命令一个事务，在事务内写 Outbox |
| adapter 不包含业务逻辑 | REST、MCP、gRPC 三种入口调用同一个 application 用例，保证人和 Agent 走同一套校验 |
| 跨模块只依赖 `api` 包 | 由 Modulith 与 ArchUnit 强制 |
| 读写分离 | 写走聚合；复杂列表和看板走 `query` 模块的投影或只读 SQL |

**「同一用例，三种入口」**这条规则很关键：人通过 REST 新建任务，Agent 通过 MCP 新建任务，Pack 通过 Open API 委托任务，最终都调用 `CreateTaskUseCase`，权限、Guard 和审计只实现一次。

---

<a id="j06"></a>
## 6. 业务模块划分

### 6.1 模块清单

| 模块 | 职责 | 拥有的核心数据 | 发布的主要事件 |
|---|---|---|---|
| `iam` | 用户同步、登录态、平台角色与权限点 | user、role、user_role | `user.disabled` |
| `project` | Teams 内建的简单项目：项目与项目成员；二期与 Pack 项目映射 | project、project_member | `project.*` |
| `org` | Team、成员（人 / Agent）、团队角色、团队生命周期、版本与启用 | team、team_member、team_version、team_enablement | `team.*`、`member.*` |
| `definition` | Collaboration Definition、阶段模板、策略、版本管理 | collab_definition、definition_version | `definition.published` |
| `session` | Team Session、运行快照、Member Session 映射 | team_session、session_snapshot、member_session | `session.*` |
| `im` | 会话（群组/线程）、消息、@、引用、已读游标、在线状态、推送 | conversation、conversation_member、message、message_mention、read_cursor | `message.created/edited/recalled` |
| `router` | 消息路由决策（No Action / Fast / Slow），确定性规则加轻量模型 | route_decision | `route.decided` |
| `fastpath` | Fast Responder：基于已授权事实快速回答 | fast_answer_log | — |
| `agent` | Agent 定义、版本、执行提供方注册（首期 opencode/ACP）、工具权限决策 | agent_definition、agent_def_version、agent_provider、permission_grant_session | `agent.definition.changed` |
| `engine` | Collaboration Loop、Policy、Stage 引擎、协作策略 | stage_instance、policy_eval_log | `stage.*` |
| `task` | 任务图、依赖、认领、状态机、验收记录、返工轮次 | task、task_dependency、task_assignment、acceptance_record、rework_round | `task.*`、`acceptance.*` |
| `mailbox` | Agent 待办：写入、聚合、领取（租约 + fencing）、确认；Activation 投影 | mailbox_item、mailbox_lease、activation_projection | `mailbox.ready` |
| `event` | 事件存储、事件目录、订阅（静态和动态）、匹配 | event_store、subscription | — |
| `hook` | 生命周期 Hook 注册、同步门禁、异步执行、恢复 | hook_def、hook_execution | `hook.*` |
| `guard` | 防循环、唤醒深度、轮次、并发与预算准入、无进展检测 | guard_counter、causal_chain | `guard.violated` |
| `approval` | 审批与真人待办（Human Todo）：处理人、期限、升级、唯一决定 | human_todo、approval_decision | `todo.*`、`approval.*` |
| `grant` | Execution Context、Resource Grant、个人委托、撤权传播 | resource_grant、delegation、exec_context | `grant.revoked` |
| `workspace` | Team/Task Workspace 元数据、路径权限、文件锁、Artifact 版本、发布 | workspace、file_lock、artifact、artifact_version | `artifact.published` |
| `context` | 共享上下文：摘要、事实、引用、上下文版本、Context Resolver | context_item、summary、context_version | `context.updated` |
| `notification` | 站内通知、外部通道（邮件 / 企业 IM）、免打扰 | notification、notify_pref | — |
| `search` | 消息、任务、产物统一检索（按权限过滤） | 检索索引 | — |
| `budget` | 预算、配额、消耗账本（Token、Turn、模型调用） | budget、usage_ledger | `budget.exceeded` |
| `audit` | 审计日志（谁在何时对什么做了什么） | audit_log | — |
| `integration` | 防腐层：Pack、Harness、文件管理、Agent Hub、AI 网关、连接器网关 | integration_call_log、pack_delegation | `pack.*` |
| `query` | 跨模块读模型：工作台、看板、注意力中心 | 投影表 | — |
| `admin` | 管理后台：系统配置、字典、运维操作 | sys_config、dict | — |
| `ops` | 对账、死信处理、人工干预、数据修复 | reconcile_task、dead_letter | — |

### 6.2 模块依赖方向

```mermaid
flowchart TB
    subgraph Entry[入口适配]
        REST[REST]
        WS[WS Gateway]
        MCPT[MCP Tools]
        GRPC[gRPC]
    end
    subgraph Collab[协作核心]
        IM[im]
        ROUTER[router]
        ENGINE[engine]
        TASK[task]
        MAIL[mailbox]
        APPR[approval]
        WSP[workspace]
    end
    subgraph Gov[治理横切]
        GUARD[guard]
        GRANT[grant]
        BUDGET[budget]
        AUDIT[audit]
    end
    subgraph Base[基础领域]
        IAM[iam]
        ORG[org]
        DEF[definition]
        SESS[session]
        EVT[event]
        HOOK[hook]
        CTX[context]
    end
    Entry --> Collab
    Collab --> Gov
    Collab --> Base
    Gov --> Base
    IM -- message.created --> ROUTER
    ROUTER -- route.decided --> MAIL
    ROUTER -.-> FAST[fastpath]
    TASK -- task.* --> EVT
    EVT -- 订阅命中 --> MAIL
    ENGINE <--> TASK
```

规则：**依赖只能自上而下；反方向的通知一律通过领域事件。**例如 `task` 不能调用 `mailbox`，而是发布 `task.assigned`，由 `mailbox` 监听后写入待办。

---

<a id="j07"></a>
## 7. 平台基础模块

这些模块与业务无关，是所有业务模块共用的「地基」，应在第一个迭代完成。

| 基础模块 | 能力 | 实现要点 |
|---|---|---|
| **ID 生成** | 全局唯一 | 【已确认】32 位无横线 UUID（MyBatis-Plus `ASSIGN_UUID`），存为 `varchar(64)`。UUID 无序，排序与分页一律用 `create_time` 或会话内 `seq`（见 8.3） |
| **统一响应与错误码** | `{code, message, data, traceId}`；错误码分段（模块前缀 + 编号） | 业务异常 `BizException(ErrorCode)`，全局处理器统一转换，HTTP 状态码语义正确 |
| **请求上下文** | 当前用户、项目、团队、执行主体（人 / Agent / 系统）、traceId、来源入口 | `RequestContext` 在 Web、MCP、gRPC、MQ 消费四种入口统一填充。虚拟线程下用 ThreadLocal 加 MDC，异步任务显式传递 |
| **项目隔离** | 【已确认】不做多租户，表中不带 tenant_id。团队挂在 Teams 内建的项目下，数据按项目与团队成员身份做权限过滤 | 权限判定统一在 `PermissionEvaluator` 中完成 |
| **公共字段** | 【已确认】`id varchar(64)`、`is_delete int2`、`create_by varchar(32)`、`create_time timestamp`、`update_by varchar(32)`、`update_time timestamp` | MyBatis-Plus 自动填充与逻辑删除插件。`create_by` 存真人用户 ID / Agent 团队成员 ID / `system`。`version` 不是公共字段，只在需要并发控制的表中保留 |
| **幂等** | 写接口支持 `Idempotency-Key`；消息支持 `client_msg_id`；Pack 委托支持 `delegation_id` | 幂等表 + 唯一约束。重复请求返回首次结果 |
| **乐观锁 / CAS** | 聚合更新带 `expected_version` | 冲突时返回 409 并附当前版本，由前端或 Agent 刷新后重试 |
| **状态机框架** | 声明式转换表：`from + command → to`，带守卫、动作、事件 | 任务、待办、Team、会话、Artifact 共用。非法转换统一报错，转换历史自动记录 |
| **Outbox** | 与业务同事务写 `outbox_event` | 由 Relay 推送到 Kafka。同时配合 Spring Modulith 进程内事件（事务提交后） |
| **Inbox** | 消费端去重 | `inbox(consumer, event_id)` 唯一约束，与业务变更同事务 |
| **持久化定时器** | 一次性和周期任务 | db-scheduler。所有「到期触发」类逻辑都放这里，不用内存定时器 |
| **分布式锁 / 租约** | 短租约 + fencing token | Redisson 用于短时互斥。强一致场景（Mailbox 领取）用数据库行锁 + lease_version |
| **限流** | 按用户、成员、团队、接口维度 | Redis 令牌桶 + Resilience4j |
| **表达式沙箱** | CEL 条件求值 | 限制可访问的变量、执行时长和复杂度 |
| **字典与配置** | 系统字典、动态配置 | 配置表 + Caffeine 缓存 + 变更事件刷新 |
| **文件适配** | 上传、下载、预签名 URL | 统一封装文件管理服务，业务模块不直接调用 S3 |
| **审计日志** | 统一 `AuditRecorder` | 关键操作通过注解或显式调用记录，异步写入，但必须保证不丢失（经 Outbox） |
| **国际化** | 错误信息与通知模板 | MessageSource，默认中文 |

---

<a id="j08"></a>
## 8. IM 多人多 Agent 通信机制

### 8.1 第一性原理：三个独立的问题

多人多 Agent 通信需要同时回答三个**相互独立**的问题：

| 问题 | 对象 | 负责模块 | 存储 |
|---|---|---|---|
| **事实**：说了什么、谁说的、@了谁、顺序、谁可见 | Message | `im` | PostgreSQL（权威） |
| **传播**：在线的人如何实时看到，离线的人如何补齐 | 推送 / 同步 | `im` gateway | Redis（非权威）+ 按游标拉取 |
| **触发**：谁需要被唤醒去工作 | Route Decision → Mailbox → Activation | `router` / `mailbox` | PostgreSQL（权威） |

> 「看到」不等于「被唤醒执行」，也不等于「获得数据授权」。三者必须分开处理。普通 IM 只解决前两个问题，多 Agent 协作的难点在第三个。

### 8.2 会话模型

| 概念 | 说明 |
|---|---|
| **Conversation（会话）** | 消息的容器。类型：`TEAM_CHANNEL`（团队群组，普通讨论）、`TASK_THREAD`（任务会话，对应 Team Session）、`SYSTEM`（系统通知）。会话级携带响应模式 `response_mode`（`LEADER_MANAGED` / `MENTION_ONLY` / `HUMAN_DISCUSSION`）及静默期可读开关 `agents_can_read`。首版不支持私聊 |
| **Conversation Member** | 会话参与者，可以是人或 Agent，引用 team_member。记录加入时间、角色、免打扰设置、历史可见起点 |
| **Message** | append-only 的不可变事实。类型：`TEXT`、`RICH`（Markdown）、`FILE`、`CARD`（任务卡、待办卡、审批卡、产物卡）、`SYSTEM`（成员加入、状态变更等）、`AGENT_OUTPUT`（Agent 的最终发言，携带 `draftId`/`attempt` 用于前端流式收敛）。每条消息携带确定性交互意图 `interaction_mode`（`NORMAL` / `ASIDE` / `FAST_ASK`），并预留 `visibility_scope`、`classifications` 与 `context_refs`（引用 DAG / 空间锚点） |
| **Mention** | 结构化 @ 元数据：`member_id`，或特殊目标 `@all_humans`、`@leader`。**只有结构化 mention 才会触发路由，正文或引用中的 “@” 字符串不触发** |
| **Reference** | 回复或引用的消息 ID（reply_to）、关联任务、关联产物与 `context_refs` |
| **Read Cursor** | 每个成员在每个会话中的 `last_read_seq` 与 `last_delivered_seq` |

**确定性交互意图（手动离合器）与 `@all`**：
- 前端向用户提供直觉开关而非要求背诵命令：`ASIDE`（仅群聊/不唤醒 Agent）、会话级 `HUMAN_DISCUSSION`（人工讨论模式，配合 `agents_can_read` 控制静默段是否允许后续 Agent 读取）、`FAST_ASK`（快问）。Router 在 Stage 0（`<5ms`）确定性拦截 `ASIDE` 与未点名的 `HUMAN_DISCUSSION`，消除规则路由对普通闲聊与请求 Leader 之间的歧义。
- `@all` 只用于通知所有真人，**不会唤醒全体 Agent**，否则一条消息就可能触发 N 个 Turn。如需唤醒 Agent，由 Router 根据策略选择候选成员。

### 8.3 顺序模型

- **会话内全序**：每个会话维护单调递增的 `seq`，在写消息的事务中分配：`UPDATE conversation SET last_seq = last_seq + 1 WHERE id = ? RETURNING last_seq`。行锁只作用于单个会话，不同会话之间不竞争。
- **语义顺序靠因果关系**：`reply_to` 与 `causation_id`（由哪个 Activation 或消息触发）表达「谁回应了谁」。
- **不做全局全序**：不同会话之间的消息顺序没有业务意义，为它付出的分布式代价不值得。
- **热点会话**：如果单个会话写入 QPS 超过数据库行锁承受能力（预计 > 500/s，需要压测验证），改为 Redis `INCR` 预分配 seq，并允许 seq 出现空洞（客户端按空洞超时处理）。首版不需要。

### 8.4 写入路径（发送消息）

```mermaid
sequenceDiagram
    participant C as 客户端 / Agent(MCP)
    participant A as im.application
    participant DB as PostgreSQL
    participant EV as 进程内事件 / Outbox
    participant GW as Gateway 扇出
    participant R as Router
    C->>A: send(conversationId, clientMsgId, content, mentions, replyTo)
    A->>A: 校验成员资格 / 发言权限 / 内容安全 / 限流 / Guard（Agent）
    A->>DB: BEGIN
    A->>DB: 按 clientMsgId 幂等检查
    A->>DB: 分配 seq，写 message、mention
    A->>DB: 写 outbox(message.created)
    A->>DB: COMMIT
    A-->>C: ack(messageId, seq, serverTime)
    EV->>GW: 提交后事件 → Redis Pub/Sub（按会话）
    GW-->>C: 推送给其他在线成员
    EV->>R: message.created（经 Kafka，保证不丢）
    R->>DB: 写 route_decision + mailbox_item（同事务）
```

要点：

1. **先落库，再返回 ack**。客户端收到 ack 就代表消息已经成为事实。
2. 推送走「事务提交后的进程内事件 + Redis Pub/Sub」，追求低延迟，**允许丢失**。
3. 路由走「Outbox → Kafka」，**不允许丢失**，保证每条消息都有一次路由决策。
4. `client_msg_id` 实现发送幂等，客户端重发不会产生重复消息。

### 8.5 推送与同步：游标是真相，推送只是加速

**连接路由**：

- 客户端连接到任意 `gateway` 实例，认证后在 Redis 中登记 `conn:{userId}`，记录 `{instanceId, connId}`，设置 TTL，由心跳续期。
- 客户端订阅它当前打开的会话。实例在本地维护 `conversationId → 连接集合`，并在 Redis 中订阅 `im:conv:{conversationId}` 频道（会话较多时改为按实例频道：`im:inst:{instanceId}`，由发送方查路由表后定向投递）。

**同步协议（客户端视角）**：

```text
1. 连接建立: AUTH(token) → AUTH_OK
2. 打开会话: SUB(conversationId, lastSeq)
   服务端：若 lastSeq < 当前 seq，先返回 SYNC(messages[lastSeq+1..], nextSeq, hasMore)
   （即使中间存在撤回/受众过滤/静默不可见消息，服务端仍推进 nextSeq，避免客户端死循环补拉）
3. 实时消息: PUSH(message{seq})
   客户端：若 seq <= localSeq → 幂等丢弃
           若 seq == localSeq + 1 → 追加并推进 localSeq
           若 seq >  localSeq + 1 → 调用 HTTP 拉取 /messages?afterSeq=localSeq，按响应 nextSeq 推进游标（允许合理空洞）
4. 已读: READ(conversationId, seq) → 更新 read_cursor（合并写，节流 1~2s）
5. 断线重连: 对所有打开的会话重新 SUB(lastSeq) 补齐
```

结论：**推送丢了没关系，靠 `afterSeq` 拉取 + `nextSeq` 推进补齐**（不再强假设可见消息的 `seq` 必须严格连续无空洞）。所以推送不需要 ACK 重传机制，Gateway 也可以保持无状态，同时也为后续受众过滤与 `EPHEMERAL` 消息留出协议兼容性。

**未读数**：`unread = conversation.last_seq - read_cursor.last_read_seq`（再减去自己发送的消息，可近似）。会话列表接口一次批量返回，不逐条计算。

**未读数展示规则【已确认】**：未读数 ≤ 99 时显示具体数字；> 99 时显示 99。接口返回 `unreadCount`（最多计到 99）和 `unreadOverflow`（是否超过 99），前端据此展示，避免对大会话做精确计数。@我 未读数采用同样规则。

### 8.6 帧协议（WebSocket）

```json
{ "t": "PUSH", "id": "f-123", "conv": "c-1", "data": { "msgId": "...", "seq": 1024, "sender": {...}, "type": "TEXT", "content": {...}, "mentions": [...], "replyTo": "...", "ts": 1765000000000 } }
```

| 帧类型 | 方向 | 说明 |
|---|---|---|
| `AUTH` / `AUTH_OK` / `AUTH_FAIL` | ↔ | 握手认证（Token 也可以放在连接 URL 的一次性 ticket 中） |
| `PING` / `PONG` | ↔ | 心跳（建议 25s） |
| `SUB` / `UNSUB` | → | 订阅或取消订阅会话，带 lastSeq |
| `SYNC` | ← | 补齐历史 |
| `SEND` / `SEND_ACK` | ↔ | 发送消息（也可以走 HTTP。HTTP 是主通道，WS 发送为可选） |
| `PUSH` | ← | 新消息、编辑、撤回 |
| `READ` | → | 上报已读 |
| `EPHEMERAL` | ↔ | 临时信号：正在输入、Agent 正在思考或执行、执行进度。**不落库** |
| `STREAM_START` / `STREAM_DELTA` / `STREAM_TOOL` / `STREAM_END` / `STREAM_ABORT` | ← | Agent 流式输出草稿（见 8.7）。`STREAM_END` 携带正式消息的 messageId 和 seq |
| `NOTIFY` | ← | 待办、审批、任务状态变化等提醒，引导客户端刷新对应数据 |
| `KICK` | ← | 撤权、会话归档、Token 过期时强制取消订阅或断开 |

### 8.7 两类数据通道

| 通道 | 内容 | 持久化 | 投递保证 |
|---|---|---|---|
| **事实通道** | 消息、消息编辑与撤回、任务卡状态 | 是 | 依靠游标补齐，最终必达 |
| **临时通道** | 在线状态、正在输入、Agent 执行进度（「正在调用工具 X」）、流式输出草稿 | 否（Redis，可丢） | 尽力而为 |

**Agent 流式输出与收敛（首版必须支持）**：

1. Worker 把执行提供方的流式事件（opencode 通过 ACP `session/update` 推送的 `agent_message_chunk`、`agent_thought_chunk`、`tool_call`、`tool_call_update`、`plan`）归一化后，通过 gRPC `ActivationService.StreamProgress` 推给 Java（携带 `draftId`、`attempt` 与单调递增 `seq`）。
2. Java 按 `activationId` 生成一个**流式草稿消息**：先向会话推送 `STREAM_START(draftId, attempt, activationId, sender)`，之后推送 `STREAM_DELTA(draftId, attempt, deltaSeq, text)`，工具调用推送 `STREAM_TOOL(draftId, toolCallId, title, status)`。
3. 增量帧只经 Redis Pub/Sub 扇出，**不落库**。每个草稿在 Redis 中保留累积文本快照（`act:draft:{draftId}`，TTL 10 分钟），晚加入或断线重连的客户端先取快照，再接增量。
4. Turn 结束时，Worker 调用 `ActivationService.CompleteTurn` 提交最终文本，Java 在一个事务中写入 `AGENT_OUTPUT` 正式消息（分配 `seq`，并在消息体中回填 `draftId` 与 `attempt`），推送 `STREAM_END(draftId, attempt, message)`。
5. **断网重连确定性收敛**：客户端若通过 `SYNC` / `afterSeq` 先收到携带 `(draftId, attempt)` 的正式 `AGENT_OUTPUT` 消息，则**立即丢弃**后续到达的同 `draftId`（且 `<= attempt`）的 `STREAM_DELTA` 帧并移除草稿，杜绝“草稿与正式消息双影”。
6. Turn 被取消或失败时推送 `STREAM_ABORT(draftId, attempt, reason, message)`，已输出的部分按策略丢弃或作为「已中断」消息落库（默认落库并标注 `interrupted=true`）。
7. **人类打断围栏（`No-New-Hops Fence`）**：当真人在任务会话中触发暂停/取消或高优打断时，Java 立即立起会话级围栏，停止自动链式唤醒（例如阻止 Agent A 刚发出的 `@B` 继续启动下一跳），并将进行中的 Turn 经 `ControlService` 通知 Worker 停止后按 `interrupted=true` 收敛落盘。
8. 背压：Java 对每个草稿按 50~100ms 合并增量再扇出；客户端处理不过来时丢弃中间帧，以快照为准。

这样既有实时体验，又不会把半成品写成事实，且在断连、重试、人类打断场景下都能确定性收敛。

### 8.8 人与 Agent 接收消息的方式不同

| 主体 | 如何「收到」消息 | 是否需要在线 |
|---|---|---|
| 人 | Gateway 推送、未读数、通知、待办卡片 | 不需要，离线后拉取 |
| Agent | **Router 决策 → Mailbox 待办 → Worker 领取 → Harness Turn 注入上下文** | 不需要。Agent 没有长连接，只在被唤醒时注入 |

- Agent 成员在会话中有成员身份（可以被 @、可以发言、有已读游标），**但不占用 WebSocket 连接**。
- Mailbox 只保存**触发引用**（消息 ID、事件 ID、任务 ID）、触发原因、优先级和因果链，不复制消息原文；对普通聊天消息触发的待办设置短防抖窗口（默认 `mailbox.debounce.ms = 2000`），避免用户连续发送多条消息被拆成多个冗余 Turn。
- Worker 组装上下文时，通过 gRPC `GetActivationContext` 取回**结构化授权事实包**（触发待办、消费游标后的增量消息、活跃决策黑板、任务状态、产物引用与会话摘要，已按该 Agent 当前权限过滤），再在 Worker 侧按 **L0–L3 Cache-Safe** 分层渲染为提供方输入，Java 不耦合模型 Prompt 格式。

### 8.9 Agent 之间的对话：异步、可持久化、带防循环

```text
Agent A 的 Turn 中调用 MCP post_message(@B)
  → im 写入消息（causation_id = A 的 activation_id，chain_depth = n+1）
  → Guard 检查：链深度、该会话 Agent 轮次、A↔B 往返次数、预算
  → Router：结构化 @B → 写 B 的 Mailbox
  → Worker 领取 → B 的 Turn → B 发言 …
```

| 防护 | 机制 |
|---|---|
| 唤醒深度 | 每条消息携带 `chain_depth`。由人触发的消息重置为 0，Agent 触发的每次 +1，超过阈值（例如 8）不再唤醒，并通知人 |
| 往返检测 | 同一对 Agent 在时间窗内往返超过 N 次，暂停自动唤醒，生成待办「是否继续」 |
| 轮次预算 | 每个 Team Session 的 Agent Turn 总数和 Token 预算，超限后停止新的调度 |
| 引用不触发 | 只有结构化 mention 才触发 |
| Fast Path 不触发 | Fast Responder 的回答默认不作为唤醒源 |
| 自触发屏蔽 | Agent 不会被自己的消息唤醒 |

### 8.10 可见性与权限

- **写入时确定受众**：消息记录 `conversation_id` 与可选的 `visibility_scope`（首版为会话全员可见。敏感附件按 Resource Grant 单独控制）。
- **读取时再次校验**：拉取历史、推送前、搜索、上下文注入四个出口都经过同一个 `MessageVisibilityPolicy`。
- **新成员历史可见性**：会话级配置 `history_visible_from`，可选「全部」或「加入之后」。
- **撤权实时生效**：成员被移除或撤权后，Gateway 收到 `grant.revoked` / `member.removed` 事件，立即对相关连接发送 `KICK`，后续拉取被拒绝。已注入 Agent 历史的内容按 `design.md` 3.4 的规则隔离 Session。

### 8.11 编辑与撤回

- **编辑**：生成新版本 `message_revision`，消息主表指向最新版本，推送 `PUSH(type=EDITED)`。Agent 侧会生成 `message.edited` 事件，是否重新路由由策略决定（默认不重新唤醒，只更新上下文）。
- **撤回**：标记 `recalled`，内容对普通成员隐藏，审计中保留。如果该消息触发的 Mailbox 待办**尚未被领取**，就取消这些待办；**已经注入 Turn** 的内容无法收回，只能发送一条撤回通知作为补充上下文。
- 撤回时间窗口、管理员删除权限可以在配置中设置。

### 8.12 容量规划起点（待压测验证）

| 指标 | 首版设计目标 |
|---|---|
| 单 `gateway` 实例连接数 | 2 万（虚拟线程 + 原生 WebSocket） |
| 消息端到端推送延迟 | P95 < 300ms（同机房） |
| 消息写入 TPS | 全局 2000/s，单会话 50/s |
| 历史消息存储 | `message` 表按月分区。热数据保留 6 个月在线，冷数据归档 |

---

<a id="j09"></a>
## 9. 多 Agent 协作链路与 Worker 契约

> 本章中的「Harness」泛指 **Agent 执行提供方**。首期提供方是 **opencode（通过 ACP 接入）**，由 Worker 中的 ACP 适配器驱动；Cimi Harness 作为后续提供方接入同一套契约。提供方差异只存在于 Worker 的适配器中，Java 侧契约不变。详见 [agent-access-opencode-acp.md](agent-access-opencode-acp.md)。

### 9.1 主链路

```mermaid
sequenceDiagram
    participant U as 人
    participant IM as im
    participant R as router
    participant MB as mailbox
    participant K as Kafka
    participant W as Dispatch Worker
    participant H as Harness
    participant MCP as Teams MCP
    participant T as task
    U->>IM: “@开发 把接口改成分页” 
    IM->>K: message.created（Outbox）
    K->>R: 消费
    R->>R: 规则：结构化 @开发 → Slow Path
    R->>MB: 写 mailbox_item（同事务写 route_decision、outbox mailbox.ready）
    MB->>K: mailbox.ready（key=memberSessionId）
    K->>W: 通知
    W->>MB: gRPC ClaimBatch(memberSessionId) → 返回 lease + fencingToken
    W->>MB: gRPC GetActivationContext
    W->>H: 发起 Turn（稳定 requestId）
    W-->>MB: gRPC ReportActivation(Submitted/Running…) → 写投影
    H->>MCP: Agent 调用 update_task / post_message / publish_artifact
    MCP->>T: 同一用例，带执行令牌鉴权
    H-->>W: Turn 终态
    W->>MB: gRPC AckBatch(fencingToken, 每条 item 的结果)
```

### 9.2 Mailbox 领取协议（防止重复执行）

- `ClaimBatch` 在数据库中执行：`SELECT … FROM mailbox_item WHERE member_session_id=? AND status='READY' ORDER BY priority, created_at FOR UPDATE SKIP LOCKED LIMIT n`，同时在 `mailbox_lease` 上做 CAS，确保**同一 Member Session 同一时刻只有一个有效租约**（会话串行）。
- 租约带 `fencing_token`（单调递增）。之后的 `ReportActivation` 与 `AckBatch` 都必须携带该 token，旧 token 一律拒绝，防止已失效的 Worker 继续写入。
- 租约有 TTL，由 Worker 通过 `RenewLease` 续期。过期后由 `scheduler` 的对账任务**先向 Harness 查询 requestId 的状态**，再决定是恢复关联、补录终态，还是允许重新领取。

### 9.3 gRPC 服务清单（Java 提供，`teams-contracts/proto`）

| 服务 / 方法 | 用途 |
|---|---|
| `MailboxService.ClaimBatch` | 领取待办批次（含聚合规则） |
| `MailboxService.RenewLease` / `ReleaseLease` | 续期或主动释放 |
| `MailboxService.AckBatch` | 逐条确认处理结果（已处理 / 跳过 / 失败可重试 / 失败终止） |
| `ActivationService.Report` | 上报 Activation 生命周期，写入 Java 投影 |
| `ActivationService.StreamProgress` | 客户端流：执行进度与流式输出，转发到 IM 临时通道 |
| `ActivationService.CompleteTurn` | 提交 Turn 最终输出、用量（含分离的 `active_exec_ms` / `wait_duration_ms`）与 `draftId`/`attempt`，Java 写成正式 `AGENT_OUTPUT` 消息 |
| `PermissionService.RequestPermission` / `GetPermissionDecision` | **异步权限契约**：执行提供方请求权限时（如 ACP `session/request_permission`），Java 按策略立即返回决定或生成真人待办返回 `PENDING` 票据；人工决出后经 `ControlService` 推送 `PERMISSION_DECIDED`（断连重连可调 `GetPermissionDecision` 补查） |
| `ContextService.GetActivationContext` | 获取本次 Turn 所需的**结构化授权事实包**（已按权限过滤；Prompt L0–L3 渲染由 Worker 负责） |
| `ExecutionContextService.IssueMcpCredential` | 为成员会话签发或轮换 Teams MCP 凭证 |
| `ControlService.WatchControls` / `AckControl` | 服务端流：暂停、取消、权限决策结果（`PERMISSION_DECIDED`）、会话关闭等控制命令下发给 Worker |

Worker 需要读取的协作事实全部通过上述接口获取，**不直连数据库**。

### 9.4 Agent 能力注入：Teams MCP Tools

Agent 在 Turn 中看到的是 Teams 提供的 MCP Tools。每次调用都携带执行令牌，Java 按「成员身份 + 会话 + 任务 + Grant」做逐次鉴权。

| Tool | 对应用例 |
|---|---|
| `post_message` / `reply_message` | 发言，可带结构化 @ |
| `read_messages` | 按游标读取会话增量（已过滤） |
| `get_task` / `list_tasks` | 查看任务与依赖 |
| `create_subtask` / `update_task` / `claim_task` / `handoff_task` | 动态任务操作（受协作策略约束） |
| `submit_for_acceptance` | 提交成果，绑定产物版本 |
| `publish_artifact` | 发布产物版本 |
| `request_approval` / `ask_human` | 生成真人待办 |
| `subscribe_event` / `register_hook` | 动态订阅（需要授权、带过期时间） |
| `get_shared_context` / `search_context` | 获取共享上下文与检索 |
| `acquire_file_lock` / `release_file_lock` | 共享文件写锁（另需存储层强制执行） |

Tools 的清单和描述根据成员权限与协作策略**动态裁剪**，没有权限的 Tool 不会出现在该 Agent 的列表中。

---

<a id="j10"></a>
## 10. 数据架构

### 10.1 表设计规范

- 表名前缀等于模块名：`im_message`、`task_task`、`mb_mailbox_item` 等。
- 主键 `id varchar(64)`，值为 32 位无横线 UUID。每张表都带公共字段（`id`、`is_delete`、`create_by`、`create_time`、`update_by`、`update_time`）；需要并发控制的表另带 `version`。时间用 `timestamp` 存北京时间。不做多租户。一期完整表结构见 [phase1-db-schema.md](phase1-db-schema.md)。
- 枚举存储为字符串（可读、便于演进），JSON 扩展字段用 `jsonb`，并对其做 Schema 校验。
- 所有表通过 `is_delete` 逻辑删除。消息、事件、审计等只追加的数据永不删除。
- 外键只在模块内部使用，跨模块只保存 ID，不建外键。

### 10.2 核心表（按模块，节选）

| 模块 | 表 | 关键字段与约束 |
|---|---|---|
| org | `org_team` | name、status（DRAFT/ENABLED/DISABLED/ARCHIVED）、owner、project_id |
| org | `org_team_member` | team_id、member_type（HUMAN/AGENT）、user_id / agent_ref、team_role，唯一键 (team_id, user_id/agent_ref) |
| org | `org_team_version` | team_id、version_no、snapshot jsonb、status |
| definition | `def_collab_definition` / `def_definition_version` | 策略、阶段、Hook、预算配置 jsonb |
| session | `sess_team_session` | team_id、kind（DISCUSSION/TASK）、snapshot_id、root_task_id、status |
| session | `sess_member_session` | session_id、member_id、harness_session_id、status（ACTIVE/ISOLATED） |
| im | `im_conversation` | type、session_id、team_id、response_mode、agents_can_read、last_seq、status（ACTIVE/ARCHIVED） |
| im | `im_conversation_member` | conversation_id、member_id、joined_at、history_visible_from_seq、mute |
| im | `im_message`（**按月分区**） | conversation_id、seq、sender_member_id、type、interaction_mode、visibility_scope、classifications、context_refs、draft_id、attempt、content jsonb、reply_to、causation_id、chain_depth、client_msg_id |
| im | `im_message_mention` | message_id、target_member_id / special |
| im | `im_read_cursor` | (conversation_id, member_id) 主键、last_read_seq |
| router | `rt_route_decision` | message_id、path（NONE/FAST/SLOW）、targets、rule_version、model_version、reason |
| task | `task_task` | session_id、parent_id、title、status、owner_member_id、assignee_member_id、acceptor_rule、priority、due_at、stage_id、version |
| task | `task_dependency` | from_task_id、to_task_id（写入时校验无环） |
| task | `task_acceptance_record` | task_id、round、input_versions jsonb、artifact_version_id、method、result、decided_by，唯一键 (task_id, input_versions_hash, purpose, round) |
| mailbox | `mb_mailbox_item` | member_session_id、trigger_type、trigger_ref、priority、causation_id、status（READY/LEASED/DONE/SKIPPED/CANCELLED）、dedup_key（唯一） |
| mailbox | `mb_lease` | member_session_id（主键）、fencing_token、holder、expires_at |
| mailbox | `mb_activation_projection` | activation_id、request_id、member_session_id、status、harness_turn_id、usage |
| approval | `appr_human_todo` | kind、target_ref、target_version、assignee、due_at、escalate_to、status、decision、decided_by，唯一决定靠 version CAS |
| event | `evt_event_store`（按月分区） | type、aggregate_type/id、aggregate_version、payload、causation_id、correlation_id |
| event | `evt_subscription` | scope、filter_cel、action、expires_at、owner |
| workspace | `ws_artifact` / `ws_artifact_version` | task_id、version_no、content_hash、file_ref、published_by、visibility |
| platform | `outbox_event` / `inbox_record` / `idempotency_record` / `scheduled_tasks` | — |
| audit | `audit_log`（按月分区） | actor、action、resource、before/after 摘要、trace_id |

### 10.3 Redis Key 设计（全部为非权威数据）

| Key | 类型 | 用途 | TTL |
|---|---|---|---|
| `conn:{userId}` | Hash | 用户在线连接 → 实例 | 60s，心跳续期 |
| `presence:{teamId}` | Set | 团队在线成员 | 随连接 |
| `im:conv:{convId}` | Pub/Sub 频道 | 消息扇出 | — |
| `im:typing:{convId}` | Hash | 正在输入 | 5s |
| `act:progress:{activationId}` | String | Agent 执行进度快照 | 10min |
| `act:draft:{draftId}` | String | 流式草稿累积文本快照 | 10min |
| `rl:{dim}:{id}` | 令牌桶 | 限流 | — |
| `perm:{memberId}:{resource}` | String | 权限判定短缓存 | 30s，撤权时主动删除 |

### 10.4 Kafka Topic 设计

| Topic | 分区键 | 生产方 | 消费方 |
|---|---|---|---|
| `teams.message` | conversationId | Outbox Relay | router、context、search、notification |
| `teams.task` | rootTaskId | Outbox Relay | event（订阅匹配）、query、integration-pack |
| `teams.mailbox` | memberSessionId | Outbox Relay | Dispatch Worker |
| `teams.collab` | sessionId | Outbox Relay | event、hook、guard、query |
| `teams.governance` | teamId | Outbox Relay | gateway（KICK）、mailbox（取消待办）、audit |
| `teams.integration.out` | businessTaskId | Outbox Relay | 对 Pack 的事件出口 |
| `*.DLT` | — | 消费失败 | ops（死信处理） |

### 10.5 数据生命周期

| 数据 | 在线保留 | 归档 |
|---|---|---|
| 消息、事件、审计 | 6~12 个月（分区） | 分区导出到对象存储，按需恢复查询 |
| Outbox / Inbox / 幂等记录 | 7~30 天 | 定期清理 |
| 已结束任务会话 | 长期在线（只读） | 归档后从默认列表隐藏 |

---

<a id="j11"></a>
## 11. 一致性与可靠性

| 场景 | 机制 |
|---|---|
| 状态变更与事件 | 同一本地事务写业务表和 `outbox_event`；Relay 投递到 Kafka（至少一次） |
| 消费去重 | `inbox_record(consumer, event_id)` 与消费逻辑同事务 |
| 事件乱序 | 事件携带 `aggregate_version`，投影只接受更高版本 |
| 并发修改 | 乐观锁 `version`；认领、待办决策用 CAS 条件更新：`UPDATE … WHERE id=? AND status=? AND version=?` |
| 任务依赖无环 | 在事务内对 `(root_task)` 加行锁，然后做 DFS 校验（单个任务图规模有限） |
| 验证记录唯一 | 唯一约束 (task_id, input_versions_hash, purpose, round)，并发创建时只有一个成功 |
| 真人待办唯一决定 | CAS 更新状态。群聊、工作台、Pack 三个入口共用同一用例 |
| 定时与超时 | db-scheduler 持久化，节点宕机后由其他节点接管 |
| 对外调用 | Resilience4j 超时、重试、熔断。不可重试的副作用调用必须带幂等键 |
| Harness 对账 | 租约过期或回调超时 → 用 requestId 查询 Harness → 按 `design.md` 15.3 决策树处理 |
| 死信 | 有界重试后进入 DLT，`ops` 后台可查看、重放、忽略，所有操作留审计 |
| 暂停与取消 | 控制命令走独立通道（`ControlService` 流 + 状态位），不排在普通 Mailbox 后面 |

**事务边界原则**：一个命令只修改一个聚合，必要时也可以修改同一模块内的少量关联聚合。跨模块的后续动作一律通过事件触发，最终一致。例外：「消息落库 + 路由所需的 Outbox」在同一事务内，「路由决策 + Mailbox 写入」在同一事务内。

---

<a id="j12"></a>
## 12. 安全架构

### 12.1 三类主体

| 主体 | 认证方式 | 授权依据 |
|---|---|---|
| 人（用户） | 企业 SSO → JWT | 平台角色（RBAC）+ 团队角色 + 资源级策略 |
| Agent（成员） | **执行令牌**：Java 为每个 Activation 签发的短期 JWT，包含 member、session、task、scope、exp | 成员在团队中的角色、协作策略、Resource Grant，逐次鉴权 |
| 系统（Pack、Worker、Harness） | mTLS 或服务 JWT | 服务白名单 + 接口级权限 |

### 12.2 授权模型

```text
是否允许 = 平台角色允许
      ∧ 是团队或会话成员
      ∧ 团队角色或协作策略允许该动作（CEL 条件）
      ∧ 资源级授权（Resource Grant / 个人委托）有效
      ∧ Guard 准入（预算、频率、链深度）
```

- **平台角色**：超级管理员、平台管理员（ADMIN）、审计员、普通用户。
- **团队角色**：Owner、Admin、Leader、Member（人）、Agent Member、Observer（只读）、Acceptor（验收人，可以按任务设置）。
- 判定逻辑统一放在 `PermissionEvaluator`，REST、MCP、gRPC 三种入口共用。
- 撤权通过 `grant.revoked` 事件实时传播：清理权限缓存、Gateway 发送 KICK、取消未领取的 Mailbox 待办、隔离 Member Session。

### 12.3 数据安全

- 日志与观测数据中禁止出现 Token、凭证、受限文档内容。日志框架统一做脱敏。
- 消息与产物的敏感字段可以配置字段级加密（按需）。
- 所有管理操作、授权变更、审批、撤回都写审计。
- 对外暴露的 MCP Tools 做入参 Schema 校验和长度限制，防止注入和超大负载。

---

<a id="j13"></a>
## 13. 接口规范

### 13.1 REST

- 路径：`/api/v1/{resource}`，例如 `/api/v1/teams/{teamId}/members`。动作类操作使用子资源：`POST /api/v1/tasks/{id}:claim`。
- 分页：列表默认用**游标分页**（`cursor`、`limit`），管理后台可以用页码分页。
- 写操作支持 `Idempotency-Key` 请求头。更新操作要求携带 `If-Match: <version>` 或请求体中的 `expectedVersion`。
- 错误码：`{ "code": "TASK_4091", "message": "任务已被其他成员认领", "traceId": "...", "details": {...} }`。
- 版本策略：新增字段向后兼容，破坏性变更升级为 `/v2`。

### 13.2 三类对外接口

| 接口面 | 使用方 | 协议 | 契约位置 |
|---|---|---|---|
| Web API + WebSocket | Vue 前端 | REST + WS | `openapi/web.yaml`、WS 帧文档 |
| Open API + Webhook | Cimi Pack、后续外部系统 | REST + 事件回调（签名） | `openapi/open.yaml`、`events/` |
| Agent / 执行面 | Harness 中的 Agent（MCP）、Dispatch Worker（gRPC） | MCP / gRPC | `proto/` |

---

<a id="j14"></a>
## 14. 可观测性

| 维度 | 内容 |
|---|---|
| Trace | 入口生成或继承 traceId。经 Outbox 和 Kafka 传递 `traceparent`，在 Worker 和 Harness 中延续。业务关联 ID：`business_task_id → session_id → task_id → collaboration_trace_id → activation_id → harness_turn_id` |
| 指标 | 业务指标：消息量、路由分布（None/Fast/Slow）、Mailbox 积压与等待时长、Activation 成功率、任务状态分布、待办逾期数、Guard 拦截次数、预算消耗。技术指标：接口延迟、数据库连接池、Outbox 延迟、Kafka 消费滞后、WS 连接数、推送延迟 |
| 日志 | JSON 格式，MDC 包含 traceId、userId、teamId、sessionId、memberId |
| 告警 | Outbox 积压、消费滞后、死信增长、对账失败、Fast Path P95 超标、预算超限、无进展任务 |
| 协作观测 | 路由决策、Mailbox、Activation 投影、Guard 事件落库，供「执行详情」页面和管理后台查询 |

---

<a id="j15"></a>
## 15. 部署架构

```mermaid
flowchart TB
    ING[Ingress / 公司 API 网关]
    subgraph K8s[Kubernetes · cimi-teams 命名空间]
        G1[teams-gateway ×N · roles=gateway<br/>会话保持非必须]
        A1[teams-api ×N · roles=api,core]
        I1[teams-intel ×N · roles=intelligence]
        S1[teams-scheduler ×2 · roles=scheduler<br/>ShedLock 互斥]
        WK[dispatch-worker ×N · Go/TS]
    end
    ING -->|/ws| G1
    ING -->|/api /open /mcp| A1
    A1 & G1 & I1 & S1 --> PG[(PostgreSQL 主从 / 高可用)]
    G1 <--> RD[(Redis Sentinel/Cluster)]
    A1 --> RD
    S1 --> KF[[Kafka]]
    KF --> A1 & I1 & WK
    WK -->|gRPC| A1
    I1 --> AIG[AI 网关]
```

| 事项 | 建议 |
|---|---|
| 镜像 | 一个镜像 `cimi-teams-server`，通过环境变量 `TEAMS_ROLES` 区分角色 |
| 配置 | `application.yml` + 环境 profile（dev/test/staging/prod），敏感配置来自 KMS/Vault |
| 健康检查 | `/actuator/health/liveness`、`/readiness`。readiness 中包含数据库、Redis、Kafka 连通性 |
| 优雅停机 | Gateway 先通知客户端重连（`KICK reason=RESTART`），再关闭。消费者提交 offset 后退出 |
| 发布 | 滚动发布。数据库迁移遵循「先兼容扩展，后收缩」，Flyway 在发布前单独执行 |
| JVM | 容器感知参数、ZGC（分代，JDK 21），堆为容器内存的 60%~70% |
| 环境 | 本地用 docker-compose（PG、Redis、Kafka）一键拉起，`roles=all` |

---

<a id="j16"></a>
## 16. 非功能目标（建议，待压测与评审）

| 类别 | 目标 |
|---|---|
| 可用性 | 核心 API 99.9%（不含 Harness） |
| 性能 | 普通查询 P95 < 200ms；消息发送 ack P95 < 150ms；Fast Path 首字 P95 < 2s |
| 可靠性 | 已 ack 的消息零丢失；已提交的事件零丢失；同一 Member Session 不出现并发 Turn |
| 恢复 | 服务实例故障时自动漂移，进行中的协作不丢失；RPO ≤ 1 分钟（取决于数据库方案） |
| 安全 | 越权访问零容忍；撤权传播 < 5s |
| 可维护性 | 模块边界检查纳入 CI；核心模块单元测试覆盖率 ≥ 70% |

---

<a id="j17"></a>
## 17. 研发规范与质量门禁

| 类别 | 规范 |
|---|---|
| 分支 | `main` 受保护；特性分支 + PR + 至少 1 人评审 |
| 提交前 | Spotless 格式化、单元测试、Modulith verify |
| CI | 编译 → 单元测试 → Testcontainers 集成测试 → ArchUnit/Modulith → OpenAPI/Proto 兼容性检查 → Sonar → 镜像构建 |
| 测试分层 | domain 单元测试（状态机、任务图、Guard 规则）> application 集成测试（真实数据库）> 端到端用例（`design.md` 21.1 验收场景）|
| 关键用例必测 | 并发认领、依赖成环拒绝、待办多入口只决定一次、v2/v3 验收版本隔离、Mailbox 租约 fencing、撤权传播、消息空洞补齐、Agent 互 @ 循环拦截 |
| 编码约定 | DTO 与领域事件使用 record；禁止在 domain 中使用 Spring 注解；时间统一用 `LocalDateTime` 表示北京时间（JVM 时区 `Asia/Shanghai`），对外序列化为带 `+08:00` 偏移的 ISO 8601；金额与 Token 用 long |
| 文档 | 每个模块维护 `README.md`（职责、表、事件、对外接口）。ADR 继续记录在 `design.md` 22 章 |

---

<a id="j18"></a>
## 18. 演进路线与决策记录

### 18.1 分期

三期的时间节点、功能项和验收清单见 [《Java 侧分期排期计划》](java-delivery-plan.md)。

### 18.2 决策记录

| 编号 | 问题 | 结论 | 状态 |
|---|---|---|---|
| J1 | Spring Boot 版本 | 4.x，配套 Spring AI 2.x | 已确认 |
| J2 | 数据库 | PostgreSQL 16+ | 已确认 |
| J3 | 消息队列 | Kafka | 已确认 |
| J4 | 是否复用公司已有 IM 网关 | 只能复用连接层，消息权威必须在 Teams | 建议 |
| J5 | ORM | MyBatis-Plus | 建议 |
| J6 | 未读数展示 | ≤ 99 显示具体数字，> 99 显示 99 | 已确认 |
| J7 | Agent 流式输出 | 首版支持逐字流式输出（见 8.7） | 已确认 |
| J8 | 首期 Agent 执行提供方 | opencode，通过 ACP 接入；Harness 后续接入 | 已确认 |
| J9 | 新成员历史消息可见性默认值 | 建议任务会话默认「全部可见」，团队群组默认「加入后可见」 | 待产品确认 |
| J10 | 是否多租户 | 不做多租户，表中不带 tenant_id | 已确认 |
| J11 | 一期项目归属 | Teams 内建简单项目表，团队必须挂在项目下；二期与 Pack 项目映射 | 已确认 |
| J12 | 一期文件存储 | 附件与产物复用公司文件管理服务，Teams 只存引用；Task Workspace 用共享文件系统 | 已确认 |
| J13 | 表公共字段 | `id varchar(64)`、`is_delete int2`、`create_by varchar(32)`、`create_time timestamp`、`update_by varchar(32)`、`update_time timestamp`；`version` 保留为业务字段 | 已确认 |
| J14 | ID 生成 | 32 位无横线 UUID | 已确认 |
| J15 | 时间存储 | `timestamp` 存北京时间，接口输出带 `+08:00` 偏移 | 已确认 |

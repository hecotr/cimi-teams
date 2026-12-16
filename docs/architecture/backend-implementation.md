# Cimi Teams 后端跨语言分层与契约

> **文档定位**：只说明后端在不同语言之间如何分层、边界在哪里、跨语言通过什么契约协作。各语言内部的实现不在本文展开。\
> 日期：2026-12-07（补强 IM 与 Agent 协作边界及异步契约改造）\
> 状态：**草案待评审**\
> 依据：[《Cimi Teams 技术架构设计》](design.md)（逻辑架构与 ADR）\
> Java 侧详细设计：[Java 后端技术架构](java/backend-java-imple.md) · [Java 应用功能清单](java/backend-java-features.md) · [Agent 接入：opencode + ACP](java/agent-access-opencode-acp.md) · [Java 分期排期](java/java-delivery-plan.md)

---

## 1. 语言与三层职责划分

系统遵循 **「运行态彻底解离，协议层原生耦合」** 原则，在后端划分为三层职责（其中前两层首期在 Java 模块化单体内按模块边界严格隔离，第三层独立运行在 TypeScript Agent Runtime / Dispatch Worker 中）：

| 层 | 语言 | 对应 design.md 部署单元 | 职责与边界 |
|---|---|---|---|
| **1. IM 通信与交互承载层** | **Java 17**（`gateway` / `im` 模块） | API Service（长连接与消息） | 会话与消息事实（`seq`）、结构化 `@`、确定性交互意图标记、受众可见性与追帧游标推进、流式草稿合帧与落盘收敛、`KICK`；**不做 LLM 语义判断，不感知执行提供方** |
| **2. 确定性协作事实与治理层** | **Java 17**（`api` / `core` / `scheduler` / `intelligence` 模块） | API Service、Collaboration Service、Intelligence Service | Team/Task/Todo/Decision/Artifact/Grant/Mailbox 等权威写入；Guard 硬红线；Teams MCP Server；权限决策与异步待办；**提供结构化授权事实包，不拼接面向具体模型的原始 Prompt** |
| **3. Agent 协作运行时（Dispatch Worker）** | **TypeScript（推荐，兼容 Go）** | Dispatch Worker | 消费唤醒、领取租约、**L0–L3 Cache-Safe Prompt 组装与长会话压缩**、驱动统一 `ExecutionDriver`（首期 `opencode/ACP`，后续 `Cimi Harness`）、流式归一化上报、异步权限桥接与控制命令执行 |
| Agent 执行提供方 | opencode（首期）/ Cimi Harness（后续） | — | 执行 Agent Turn（单成员会话隔离） |
| 前端 | Vue | — | 只通过 Java 的 REST 与 WebSocket 接入 |

```mermaid
flowchart LR
    FE[Vue 前端] -- REST / WS --> J[Java 模块化单体]
    PACK[Cimi Pack] -- Open API / Webhook --> J
    J -- Kafka: teams.mailbox --> W[Dispatch Worker · Agent Runtime TS]
    W -- gRPC (事实/控制/流式/异步权限) --> J
    W -- ACP · stdio --> OC[opencode]
    W -. 后续 .-> HG[Cimi Harness]
    OC -- MCP over HTTP --> J
    J --> DB[(PostgreSQL)]
```

## 2. 权威边界

**核心规则：协作事实只由 Java 写入；执行事实由 Worker 持有；跨语言只走契约。**

| 事实 | 权威方 | 另一方如何获得 |
|---|---|---|
| 团队、会话、消息、交互意图、任务、待办、决策黑板、验收、授权、产物元数据、Mailbox | Java | Worker 通过 gRPC 查询结构化事实包；不能直连数据库 |
| Activation 执行生命周期、活跃/等待耗时拆分、进程与会话运行状态 | Worker | 通过 gRPC 上报，Java 保存只读投影 |
| Agent 会话历史、Prompt L0–L3 渲染与压缩、模型和工具调用细节 | Worker + 执行提供方（opencode / Harness） | Java 只保存关联 ID、结构化事实与 `consumed_seq`，排查时下钻 |

硬约束：

- Worker **不持有数据库凭证**，所有协作事实写入必须经 Java 的 gRPC 接口或 Agent 的 Teams MCP Server。
- Agent 在执行中只能通过 **Teams MCP Server** 修改协作事实（发言、建任务、提交产物、记录决策），并逐次鉴权。
- Java **保持对底层 Provider 与 Prompt 拼接格式无知**：`ContextService.GetActivationContext` 只返回经权限过滤的**结构化事实包**，由 Worker 侧按 `L0–L3 Cache-Safe` 规则渲染并按 Provider 特性管理会话压缩。
- Worker 不做业务权限裁决（是否允许、该唤醒谁），只执行 Java 已经做出的决定；需要权限裁决时调用 Java 的**异步权限契约**（`RequestPermission` + `ControlService` 决策推送），不通过长连接同步阻塞持锁。

## 3. Dispatch Worker（Agent Runtime）职责

| 职责 | 说明 |
|---|---|
| 消费唤醒通知 | 订阅 Kafka `teams.mailbox`（按 memberSessionId 分区） |
| 领取待办 | 调用 Java `ClaimBatch`，获得租约与 fencing token；按 TTL 续期 |
| 组装执行输入与 Prompt | 调用 Java `GetActivationContext`（取结构化事实包）、`IssueMcpCredential`；按 **L0–L3 Cache-Safe** 分层渲染为目标 Provider 输入，负责长会话压缩或重建策略 |
| 驱动执行提供方（`ExecutionDriver`） | 抽象统一驱动契约：首期 `OpencodeAcpDriver`（管理 `opencode acp` 进程，调用 `session/new`、`session/prompt`、`session/cancel` 等）；后续 `CimiHarnessDriver`（原生支持零算力 `YIELD_SUSPEND` / `YIELD_WAIT_EVENT`） |
| 流式转发与完成 | 把提供方的流式事件归一化后经 `StreamProgress` 推给 Java（带 `draft_id` / `attempt` / `seq`）；Turn 结束调用 `CompleteTurn` 上报终态与**分离的活跃/等待耗时** |
| 异步权限请求桥接 | 把 ACP `session/request_permission` 转为 Java `PermissionService.RequestPermission`（立即返回决策或 `PENDING` 票据），通过 `ControlService.WatchControls` 接收人工审批结果（断连可调用 `GetPermissionDecision` 补查），再回填给提供方 |
| 上报与确认 | `ActivationService.Report` 上报生命周期，`AckBatch` 逐条确认待办 |
| 控制命令 | 订阅 Java `ControlService.WatchControls`，执行暂停、取消、权限结果下发与会话关闭 |
| 进程管理 | 进程复用、空闲回收、崩溃重启、资源上限 |

Worker **推荐采用 TypeScript**：ACP 官方提供一等 TypeScript SDK（`@agentclientprotocol/sdk`），与 `opencode` / MCP 生态天然一致，且便于与前端和自动化契约测试套件共享 Schema。无论最终语言实现如何，上述三层边界与 `contracts/` 契约保持不变。

## 4. 跨语言契约

| 契约 | 方向 | 协议 | 维护位置 |
|---|---|---|---|
| 唤醒通知 | Java → Worker | Kafka 事件（JSON Schema / Avro） | `contracts/events/` |
| 待办领取、上下文、执行令牌、上报、流式、权限决策、控制 | Worker ↔ Java | gRPC + Protobuf | `contracts/proto/` |
| 协作动作 | Agent → Java | MCP（Streamable HTTP） | Java MCP Server 的 Tool Schema |
| 执行驱动 | Worker → opencode | ACP（JSON-RPC 2.0 over stdio） | ACP 官方规范 |
| 前端与 Pack | → Java | REST（OpenAPI 3）+ WebSocket 帧协议 + Webhook | `contracts/openapi/` |

gRPC 服务清单见 [Java 架构 9.3 节](java/backend-java-imple.md#j09)。

**契约变更流程**：先改 schema → CI 中 `buf breaking` 与 OpenAPI diff 检查兼容性 → 生成各语言客户端 → 双端实现。禁止口头约定字段。

## 5. 跨语言一致性规则

| 规则 | 说明 |
|---|---|
| 幂等 | 所有写接口带幂等键；事件带 `event_id`；对执行提供方的请求带稳定 `request_id` |
| 串行与防重 | 同一 Member Session 同时只有一个有效租约；Worker 的上报与确认必须带 fencing token，旧 token 被拒绝 |
| 瞬态流与持久收敛 | 流式草稿带 `(draft_id, attempt, seq)`，正式消息 `AGENT_OUTPUT` 回填 `draft_id` 与 `attempt`；客户端凭此做确定性原子替换并丢弃迟到流帧；追帧游标按服务端返回的 `nextSeq` 推进，允许受众过滤或静默消息产生的序列空洞 |
| 活跃与等待时长分离 | 审批等待、事件等待计入 `wait_duration_ms`，**不计入**模型/沙箱活跃执行时长 `active_exec_ms`，不触发执行超时误杀 |
| 版本 | 回写带 `aggregate_version`，旧版本拒绝覆盖 |
| 事件格式 | 统一包含 `event_id`、`schema_version`、`occurred_at`、`aggregate_id`、`aggregate_version`、`causation_id`、`correlation_id` |
| Trace | W3C Trace Context 贯穿 Java → Kafka → Worker → 执行提供方；业务关联 ID：`business_task_id → task_id → activation_id → provider_session_id / turn` |
| 时间 | gRPC 用 `google.protobuf.Timestamp`；REST、WebSocket、Kafka 事件中的时间用带 `+08:00` 偏移的 ISO 8601 字符串；数据库按北京时间存储 |
| 错误 | gRPC 状态码 + 统一业务错误码（与 Java 错误码表一致） |

## 6. 工程组织

建议 monorepo（当前仓库已落地 `contracts/` 契约目录作为唯一来源）：

```text
cimi-teams/
├── contracts/   # proto、openapi、events（唯一契约来源）
├── server/      # Java 模块化单体
├── worker/      # Dispatch Worker / Agent Runtime（推荐 TypeScript）
├── web/         # Vue 前端
└── docs/
```

Java 侧提供 Worker 模拟器与契约测试，Worker 侧提供 Java 接口 Mock 与可编程 Mock ACP Agent（支持断连、强杀、旧 fencing token 回放与不变量断言），双方可以先各自开发再联调。

## 7. 部署与扩展

| 单元 | 扩展依据 |
|---|---|
| Java `gateway` 角色 | 在线连接数 |
| Java `api` / `core` 角色 | QPS、事件吞吐 |
| Java `intelligence` 角色 | 模型调用量 |
| Dispatch Worker + opencode 进程 | Mailbox 积压、活跃 Member Session 数 |

所有单元都没有本地权威状态，可以滚动更新和随意扩缩容。

## 8. 跨语言验收要点

| 编号 | 场景 | 预期 |
|---|---|---|
| IA-01 | 跨语言调用（gRPC + 事件） | 契约一致；旧版本回写、旧 fencing token 被拒绝 |
| IA-02 | Worker 积压扩容 | 按积压扩展，权威状态不丢 |
| IA-03 | 强杀 Worker 或 opencode 进程 | 租约过期后对账恢复，不重复派工，同一会话不并发两个 Turn |
| IA-04 | 跨语言 Trace | 从 business_task_id 能查到 Activation 和 opencode 会话 |
| IA-05 | Worker 尝试直连数据库 | 无此路径（无凭证、网络策略禁止） |
| IA-06 | Turn 之外的 MCP 写调用 | 被拒绝（没有有效租约） |
| IA-07 | 流式吐字中途客户端断网并在落盘前后重连 | 凭 `draftId` 与 `nextSeq` 原子收敛，零丢字、零双影、无空洞死循环 |
| IA-08 | 审批等待期间 Java 实例滚动重启 | 异步 `RequestPermission` + `ControlService` / `GetPermissionDecision` 无损衔接，不中断在途审批 |
| IA-09 | 人发送 `ASIDE` 或开启人工讨论模式 | Stage 0 规则直接拦截，零 Mailbox 写入、零 Agent 唤醒 |
| IA-10 | 人类下达暂停/取消或高优打断正在链式互唤的 Agent | 立起 `No-New-Hops` 围栏，阻止后续自动唤醒，在途输出按 `interrupted=true` 收敛落盘 |

## 9. 风险

| 风险 | 应对 |
|---|---|
| 契约漂移 | `contracts/` 单一来源 + CI 兼容性检查 + 生成客户端 |
| Worker 越界做业务判断或写库 | 无数据库凭证；权限与业务规则裁决只能调用 Java 接口；代码评审 |
| Java 越界拼装 Provider 私有 Prompt 导致缓存击穿 | `GetActivationContext` 仅返回结构化授权事实；Prompt 渲染与压缩收口在 Worker |
| opencode 的 ACP 支持范围不符合预期 | 一期前两周完成 PoC，不足部分由 `OpencodeAcpDriver` 与重建上下文兜底（见 [Agent 接入设计](java/agent-access-opencode-acp.md) 第 11 节） |
| Worker 语言迟迟未定，影响一期 | 推荐锁定 TypeScript 并先交付 `contracts/proto` 与 Mock 双向联调 |

# Cimi Teams 后端跨语言分层与契约

> **文档定位**：只说明后端在不同语言之间如何分层、边界在哪里、跨语言通过什么契约协作。各语言内部的实现不在本文展开。\
> 日期：2026-12-06\
> 状态：**草案待评审**\
> 依据：[《Cimi Teams 技术架构设计》](design.md)（逻辑架构与 ADR）\
> Java 侧详细设计：[Java 后端技术架构](java/backend-java-imple.md) · [Java 应用功能清单](java/backend-java-features.md) · [Agent 接入：opencode + ACP](java/agent-access-opencode-acp.md) · [Java 分期排期](java/java-delivery-plan.md)

---

## 1. 语言分层

| 层 | 语言 | 对应 design.md 部署单元 | 职责 |
|---|---|---|---|
| 应用层 + IM + 协作控制面 + 智能层 | **Java 21**（模块化单体） | API Service、Collaboration Service、Intelligence Service | 全部协作事实的权威写入；IM；路由；MCP Server；Pack 集成 |
| Agent Loop 交互层（Dispatch Worker） | **Go 或 TS（待定）** | Dispatch Worker | 消费待办、驱动执行提供方（首期 opencode/ACP）、上报执行生命周期、流式转发 |
| Agent 执行提供方 | opencode（首期）/ Cimi Harness（后续） | — | 执行 Agent Turn |
| 前端 | Vue | — | 只通过 Java 的 REST 与 WebSocket 接入 |

```mermaid
flowchart LR
    FE[Vue 前端] -- REST / WS --> J[Java 模块化单体]
    PACK[Cimi Pack] -- Open API / Webhook --> J
    J -- Kafka: teams.mailbox --> W[Dispatch Worker · Go/TS]
    W -- gRPC --> J
    W -- ACP · stdio --> OC[opencode]
    W -. 后续 .-> HG[Cimi Harness]
    OC -- MCP over HTTP --> J
    J --> DB[(PostgreSQL)]
```

## 2. 权威边界

**核心规则：协作事实只由 Java 写入；执行事实由 Worker 持有；跨语言只走契约。**

| 事实 | 权威方 | 另一方如何获得 |
|---|---|---|
| 团队、会话、消息、任务、待办、验收、授权、产物元数据、Mailbox | Java | Worker 通过 gRPC 查询；不能直连数据库 |
| Activation 执行生命周期、进程与会话运行状态 | Worker | 通过 gRPC 上报，Java 保存只读投影 |
| Agent 会话历史、模型和工具调用细节 | 执行提供方（opencode / Harness） | 只保存关联 ID，排查时下钻 |

硬约束：

- Worker **不持有数据库凭证**，所有写入经 Java 的 gRPC 接口。
- Agent 在执行中只能通过 **Teams MCP Server** 修改协作事实（发言、建任务、提交产物），并逐次鉴权。
- Worker 不做业务判断（是否允许、该唤醒谁），只执行 Java 已经做出的决定；需要判断时（例如工具权限请求）调用 Java 的决策接口。

## 3. Dispatch Worker 职责

| 职责 | 说明 |
|---|---|
| 消费唤醒通知 | 订阅 Kafka `teams.mailbox`（按 memberSessionId 分区） |
| 领取待办 | 调用 Java `ClaimBatch`，获得租约与 fencing token；按 TTL 续期 |
| 组装执行输入 | 调用 Java `GetActivationContext`、`ExecutionContextService.Issue` |
| 驱动执行提供方 | 首期：管理 `opencode acp` 进程，作为 ACP Client 调用 `session/new`、`session/prompt`、`session/cancel` 等；后续：Harness 适配器 |
| 流式转发 | 把提供方的流式事件归一化后经 `StreamProgress` 推给 Java；Turn 结束调用 `CompleteTurn` |
| 权限请求转发 | 把 ACP `session/request_permission` 转给 Java `PermissionService.Decide`，回填结果 |
| 上报与确认 | `ActivationService.Report` 上报生命周期，`AckBatch` 逐条确认待办 |
| 控制命令 | 订阅 Java `ControlService.WatchControls`，执行暂停与取消 |
| 进程管理 | 进程复用、空闲回收、崩溃重启、资源上限 |

Worker 用 Go 还是 TS 暂不决定。选型时重点看两点：ACP Client SDK 的成熟度（ACP 官方提供 TypeScript SDK），以及团队的工程积累。无论选哪种，上述边界和契约都不变。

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
| 版本 | 回写带 `aggregate_version`，旧版本拒绝覆盖 |
| 事件格式 | 统一包含 `event_id`、`schema_version`、`occurred_at`、`aggregate_id`、`aggregate_version`、`causation_id`、`correlation_id` |
| Trace | W3C Trace Context 贯穿 Java → Kafka → Worker → 执行提供方；业务关联 ID：`business_task_id → task_id → activation_id → provider_session_id / turn` |
| 时间 | gRPC 用 `google.protobuf.Timestamp`；REST、WebSocket、Kafka 事件中的时间用带 `+08:00` 偏移的 ISO 8601 字符串；数据库按北京时间存储 |
| 错误 | gRPC 状态码 + 统一业务错误码（与 Java 错误码表一致） |

## 6. 工程组织

建议 monorepo：

```text
cimi-teams/
├── contracts/   # proto、openapi、events（唯一契约来源）
├── server/      # Java 模块化单体
├── worker/      # Dispatch Worker（Go 或 TS）
├── web/         # Vue 前端
└── docs/
```

Java 侧提供 Worker 模拟器与契约测试，Worker 侧提供 Java 接口的 Mock，双方可以先各自开发再联调。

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

## 9. 风险

| 风险 | 应对 |
|---|---|
| 契约漂移 | contracts 单一来源 + CI 兼容性检查 + 生成客户端 |
| Worker 越界做业务判断或写库 | 无数据库凭证；判断类逻辑只能调用 Java 接口；代码评审 |
| opencode 的 ACP 支持范围不符合预期 | 一期前两周完成 PoC，不足部分由 Java 侧兜底（见 [Agent 接入设计](java/agent-access-opencode-acp.md) 第 11 节） |
| Worker 语言迟迟未定，影响一期 | Java 先交付 Proto 与 Worker 模拟器；语言选定后直接按契约实现 |

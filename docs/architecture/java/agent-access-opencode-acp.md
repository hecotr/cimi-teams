# Agent 接入设计：opencode + ACP（首期执行提供方）

> **文档定位**：说明首期如何把 opencode 作为 Agent 的底层执行提供方，通过 ACP（Agent Client Protocol）接入 Cimi Teams，以及 Java 侧与 Worker（Agent Runtime）各自承担的职责。\
> 日期：2026-12-07（升级为结构化上下文事实包、L0–L3 Prompt 分层、异步权限契约与 `ExecutionDriver` 抽象）\
> 状态：**草案待评审**。ACP 方法名与字段以 ACP 官方规范为准；opencode 的配置注入方式、`session/load` 支持情况等需要按选定的 opencode 版本实测确认。\
> 相关文档：[Java 后端技术架构](backend-java-imple.md) · [Java 应用功能清单](backend-java-features.md) · [跨语言分层](../backend-implementation.md)

---

## 1. 结论

| 问题 | 结论 |
|---|---|
| 首期谁来执行 Agent | **opencode**，以 `opencode acp` 子进程方式运行 |
| 用什么协议驱动 | **ACP**：JSON-RPC 2.0，经 stdio 通信。Teams 一方是 ACP **Client**，opencode 是 ACP **Agent** |
| ACP Client 放在哪 | **Dispatch Worker（Agent Runtime）的 `OpencodeAcpDriver`**（与 opencode 进程同机、同容器网络）。stdio 协议要求 Client 和 Agent 进程在一起，Java 不直接持有 opencode 进程 |
| Java 负责什么 | Agent 定义、执行提供方注册、Teams MCP Server、异步权限决策与真人待办、**结构化授权事实包组装**、流式输出转发与落库、执行投影、审计与预算 |
| Worker 负责什么 | 消费唤醒、**L0–L3 Cache-Safe Prompt 渲染与长会话压缩**、统一 `ExecutionDriver` 驱动、进程生命周期、异步权限桥接、活跃/等待耗时统计 |
| 和 Harness 的关系 | Worker 内部抽象为 **`ExecutionDriver`**（对应 Java 侧 **Agent Provider** 注册）。首期只实现 `OPENCODE_ACP`（`OpencodeAcpDriver`）；`CIMI_HARNESS`（`CimiHarnessDriver`，支持零算力 `YIELD_SUSPEND` / `YIELD_WAIT_EVENT`）后续接入同一套 Java 契约，Java 代码不需要改 |

一句话：**Java 只认「结构化协作事实 + Agent Provider 契约」，Prompt 拼接、会话压缩以及 opencode/ACP/Harness 的细节全部封装在 Worker 的 `ExecutionDriver` 里。**

---

## 2. 分工

```mermaid
flowchart LR
    subgraph Java[Java 模块化单体]
        DEF[Agent 定义 / Provider 注册]
        MB[Mailbox / Activation 投影]
        CTX[结构化事实上下文包]
        PERM[异步权限决策 PermissionService]
        CTRL[控制命令流 ControlService]
        MCP[Teams MCP Server]
        IM[IM 流式草稿 / 正式消息]
    end
    subgraph Worker[Dispatch Worker · Agent Runtime]
        PA[L0-L3 Prompt 组装与压缩]
        RUN[ExecutionDriver · OpencodeAcpDriver]
    end
    subgraph Sandbox[执行容器]
        OC[opencode acp 进程]
        WS[(Task Workspace 挂载)]
    end
    AIG[AI 网关]
    MB -- gRPC ClaimBatch --> RUN
    CTX -- gRPC GetActivationContext(结构化事实) --> PA --> RUN
    RUN -- stdio JSON-RPC (ACP) --> OC
    OC -- session/update --> RUN
    RUN -- StreamProgress / CompleteTurn --> IM
    OC -- session/request_permission --> RUN
    RUN -- gRPC RequestPermission(非阻塞) --> PERM
    CTRL -- PERMISSION_DECIDED / CANCEL --> RUN
    OC -- MCP over HTTP --> MCP
    OC -- 模型调用 --> AIG
    OC --- WS
    DEF -- 渲染 opencode 配置 --> RUN
```

| 职责 | Java | Worker / Agent Runtime（`ExecutionDriver`） | opencode（ACP Agent） |
|---|---|---|---|
| Agent 定义（模型、指令、工具权限策略） | **权威存储**、版本化 | 读取后渲染成 opencode 配置 | 按配置运行 |
| 进程生命周期 | — | 启动、复用、回收、崩溃重启 | — |
| ACP 会话与压缩 | 保存 `provider_session_id` 映射与 `consumed_seq` | 调用 `session/new`、`session/load`，决定上下文压缩或会话重建 | 维护会话历史 |
| 每次 Turn 的输入 | **返回按权限过滤的结构化事实包** | 按 **L0–L3 Cache-Safe** 分层渲染为 ACP ContentBlock，调用 `session/prompt` | 执行推理与工具 |
| 流式输出 | 转发到 IM 临时通道；结束时**落正式消息（带 `draftId`/`attempt`）** | 把 `session/update` 归一化后推给 Java，拆分活跃与等待耗时 | 推送 `session/update` |
| 工具权限请求 | **按策略立即决定**，或生成真人待办返回 `PENDING` 票据；决出后经 `ControlService` 推送 | 调用异步 `RequestPermission`，本地挂起 ACP 请求直至收到控制流结果或超时 | 等待结果 |
| 协作动作（发言、建任务、提交产物） | **Teams MCP Server** 鉴权并执行 | — | 调用 MCP Tools |
| 取消 | 下发控制命令并立起 `No-New-Hops` 围栏 | 调用 `session/cancel` | 停止当前 Turn |
| 文件 | Workspace 元数据、锁、产物发布 | 把 Task Workspace 挂载为 cwd | 在 cwd 内读写 |

---

## 3. ACP 协议映射

| Teams 概念 | ACP 调用 | 说明 |
|---|---|---|
| 进程就绪 | `initialize` | Client 声明 `protocolVersion` 与 `clientCapabilities`。首期**不声明** `fs` 和 `terminal` 能力，让 opencode 使用自带工具在沙箱内操作文件和命令，简化 Client 实现。读取 Agent 返回的 `agentCapabilities`（`loadSession`、`promptCapabilities`、`mcpCapabilities`） |
| 新建 Member Session | `session/new` | 参数：`cwd` = 该成员在 Task Workspace 中的工作目录；`mcpServers` = Teams MCP Server（HTTP 方式，带成员会话凭证请求头）及 Agent 定义中允许的其他 MCP |
| 恢复 Member Session | `session/load` | 仅当 `agentCapabilities.loadSession = true` 时使用；否则新建会话，并由 Java 提供重建上下文（摘要 + 增量） |
| 一次 Activation（Turn） | `session/prompt` | `prompt` 为 ContentBlock 数组：`text`（触发消息与增量上下文）、`resource_link`（Workspace 文件、产物）。返回 `stopReason` |
| 流式输出 | `session/update`（通知） | 见第 6 节映射表 |
| 工具权限 | `session/request_permission`（Agent → Client 请求） | 见第 5 节 |
| 取消 / 暂停 | `session/cancel`（通知） | Turn 以 `stopReason = cancelled` 结束 |
| 模式切换（可选） | `session/set_mode` | 如果 opencode 暴露 plan / build 等模式，可以按任务阶段切换，首期可不用 |

`stopReason` 与 Activation 终态的对应关系：

| stopReason | Activation 终态 | Mailbox 处理 |
|---|---|---|
| `end_turn` | SUCCEEDED | 本批待办标记 DONE |
| `cancelled` | CANCELLED | 未处理的待办退回 READY 或取消（按控制命令语义） |
| `max_tokens` / `max_turn_requests` | SUCCEEDED（标注截断） | 标记 DONE，并生成一条「输出被截断」系统提示，由策略决定是否续跑 |
| `refusal` | FAILED（不重试） | 标记 FAILED，通知人 |
| 进程崩溃 / 协议错误 | UNKNOWN → FAILED（`retryable=true`，`AckBatch` 上报 `FAILED_RETRYABLE`） | 见第 8 节；`consumed_seq` 仅在 `SUCCEEDED` 或 `YIELDED` 时推进（R19） |

---

## 4. Agent 定义（Java 权威存储）

首期 Agent 来自 Teams 自己维护的 Agent 定义（与 Agent Hub 打通后改为引用 Hub）。字段：

| 字段 | 说明 |
|---|---|
| `name` / `description` / `avatar` | 展示信息；描述也供 Router 选人使用 |
| `provider` | `OPENCODE_ACP`（首期唯一）、`CIMI_HARNESS`（后续） |
| `model` | 模型标识，统一经 AI 网关（OpenAI 兼容接口）调用 |
| `instructions` | 角色指令（相当于 opencode 的 AGENTS.md / agent prompt） |
| `tool_policy` | opencode 内置工具的权限策略：如 `bash`、`edit`、`webfetch` 分别设为 `allow` / `ask` / `deny`，可按命令模式细化 |
| `extra_mcp_servers` | 允许额外挂载的 MCP 服务（白名单） |
| `limits` | 单 Turn 最长时长、最大 Token、并发上限 |
| `version` | 定义变更生成新版本；Member Session 记录使用的版本 |

Worker 读取 Agent 定义后渲染为 opencode 配置文件，在启动进程时注入（具体注入方式，如配置文件路径或环境变量，按 opencode 版本实测确定）。AI 网关的密钥由 Worker 从密钥服务获取，按 Agent 维度限额，**不经过 Java 明文传递**。

---

## 5. 异步权限决策（非阻塞 gRPC 票据模型）

opencode 在执行需要授权的工具（例如执行命令、修改文件）时，会向 Client 发 `session/request_permission`，附带工具调用信息和可选项（`allow_once`、`allow_always`、`reject_once`、`reject_always`）。

**关键改造**：Java 与 Worker 之间**不使用 600 秒同步阻塞 RPC**，改为「异步票据 + `ControlService` 推送 + 断连补查」模型，避免 Java 实例滚动发布或网络闪断误杀审批中的执行：

```mermaid
sequenceDiagram
    participant OC as opencode
    participant R as Worker (OpencodeAcpDriver)
    participant J as Java PermissionService
    participant C as Java ControlService
    participant H as 真人
    OC->>R: session/request_permission(toolCall, options)
    R->>J: gRPC RequestPermission(activationId, toolCall, rule_pattern_hint)
    alt 策略直接允许 / 拒绝
        J-->>R: status=DECIDED (allow_once / reject_once)
    else 需要人工
        J->>H: 生成真人待办（审批卡片）
        J-->>R: status=PENDING (todo_id, expires_at) — 立即返回
        Note over R: 记录等待开始时间(计入 wait_duration_ms)，<br/>本地挂起 ACP 请求并按周期 RenewLease，<br/>每 15s 及到期时调 GetPermissionDecision 兜底（R17）
        H-->>J: 批准 / 拒绝（或 db-scheduler 超时触发 REJECT_ONCE）
        J->>C: 经 Redis ctl:worker:{workerId} 路由推送 PERMISSION_DECIDED（R17）
        C-->>R: 收到决策
    end
    R-->>OC: outcome(selected optionId)
```

| 规则 | 说明 |
|---|---|
| 决策顺序 | 平台禁止项 → Agent 定义的 `tool_policy` → 协作定义的策略 → 已有的「本会话总是允许」记录 → 都不命中则转人工 |
| `allow_always` 与规则提示 | 只在**当前 Member Session** 内生效，记录在 Java，可随时撤销；不会写成全局放行。Worker 在 `RequestPermission` 中传入 `rule_pattern_hint` 落入 `agt_permission_decision.pattern_hint`，为 `ALLOW_ALWAYS` 提供精确匹配模式（R21） |
| 跨实例路由与持久兜底 | `ControlService` 跨实例经 Redis 频道 `ctl:worker:{workerId}` 路由推送；Worker 在等待权限期间每 15 秒调用一次 `GetPermissionDecision`，到 `expires_at` 时再补查一次；取消命令由 `ReportAlive` 响应中的 `activation_ids_to_abort` 兜底（R17） |
| 待办作废闭环 | Activation 进入终态时，Java 同事务作废其 `OPEN` 权限待办（`void_reason='ACTIVATION_ENDED'`，对应决定 `source='VOIDED'`），防止已结束的 Turn 仍被审批（R21） |
| 人工等待与租约例外（R22） | 生成真人待办，带超时（默认 10 分钟）；超时由 Java 侧 `db-scheduler` 确定性判定为 `REJECT_ONCE` 并下发控制流。等待期间仅计入 **`wait_duration_ms`**，**不计入** `active_exec_ms` 执行超时。**显式例外（与 `design.md` 3.4 兼容）**：Turn 内工具审批属于 Harness 层面等待，一期受限于 opencode stdio 协议需保活进程并继续持有租约（照常 `RenewLease`）以保证串行，但**不计入** `maxConcurrentTurnsPerTeam`（不占团队执行槽位），只计入 Worker 物理进程上限 |
| 向 Harness 零算力等待演进 | 退出条件：后续 `CimiHarnessDriver` 接入支持 `YIELD_SUSPEND` 后，审批等待释放租约与容器算力，审批完成后由新 Turn 恢复，回到 `design.md` 3.4 原始语义，Java 契约无需变更（R22） |
| 审计 | 每次决策记录：工具、参数摘要、决策来源、决策人 |

---

## 6. 流式输出映射

| ACP `session/update` 类型 | 归一化事件（gRPC StreamProgress） | IM 帧 |
|---|---|---|
| `agent_message_chunk` | `TEXT_DELTA` | `STREAM_DELTA` |
| `agent_thought_chunk` | `THOUGHT_DELTA` | 默认不展示给普通成员，执行详情页可看 |
| `tool_call` | `TOOL_START(toolCallId, title, kind)` | `STREAM_TOOL(status=running)` |
| `tool_call_update` | `TOOL_UPDATE(toolCallId, status, 摘要)` | `STREAM_TOOL(status=completed/failed)` |
| `plan` | `PLAN(entries)` | 临时信号帧（二期，R11），一期存入 Redis 进度快照供详情页展示 |
| 其他（命令列表、模式变更等） | 忽略或仅记录 | — |

Turn 结束时 Runner 把累积的 `agent_message_chunk` 文本作为最终输出，调用 `CompleteTurn`，由 Java 写入 `AGENT_OUTPUT` 正式消息（是否自动落为消息由 Agent 定义配置，默认开启）。Agent 也可以在 Turn 中主动调用 MCP `post_message`，这类消息直接是正式消息。流式草稿快照、帧格式与终止映射表（`STREAM_END` / `STREAM_ABORT`）以 [phase1-api.md §17](phase1-api.md) 为权威，收敛逻辑见 [Java 架构 8.7 节](backend-java-imple.md#j08)（R5、R6）。

---

## 7. 结构化上下文注入、L0–L3 Prompt 分层与 Teams MCP

为保持 Java 对模型与 Provider 提示词格式无知，并保护多 Turn 下的 **Prompt Cache 命中率**，上下文字段按「Java 提供结构化事实 → Worker 按 L0–L3 渲染」分工：

| 层次 | 内容 | 权威来源 | 生命周期与缓存属性 |
|---|---|---|---|
| **L0 领域基座** | Agent 定义中的 `instructions` + Teams MCP 协作工具使用约定 | Java `AgentRuntimeConfig` → Worker 渲染 | 按 Agent 定义版本冻结 |
| **L1 任务初始态** | 团队协作说明、成员角色与职责、当前任务目标与验收标准、初始产物引用 | Java `GetActivationContext`（`bootstrap=true`）→ Worker 渲染 | **按 `member_session_id` 冻结**，仅首次 Turn 注入，后续绝不改写 |
| **L2 历史轨迹** | Provider 侧已提交的线性历史 Turn | opencode / Harness 会话历史 | 只追加（Append-Only） |
| **L3 本轮动态后缀** | 触发本次唤醒的待办/消息、自 `consumed_seq` 后的增量消息、活共识决策（`human_verified` 优先）、任务状态与产物增量、会话摘要（如有） | Java `GetActivationContext`（结构化事实包）→ Worker 渲染 | **仅追加在最新一次 `session/prompt` 末尾** |

- **长会话压缩归属（明确 A5 边界）**：日常单会话内压缩交由执行提供方（opencode / Harness）处理；当触发撤权隔离、Provider 不可恢复（`loadSession=false`）或 Worker 检测到上下文超限时，由 Worker 主动新建会话并以 `bootstrap=true` 请求 Java 下发结构化重建事实包（目标 + 活跃决策 + 最新分段摘要 + 未消费增量 + 产物引用）。

**Teams MCP 鉴权**：

- `session/new` 时注入的 MCP 凭证是**成员会话级凭证**（绑定 `member_session` 及 `credential_worker_id`，而不是单个 Turn），因为 ACP 会话中途无法替换 MCP 配置；新进程启动或 `ClaimBatch` 发现持有者变化时作废旧凭证并重新签发（R24）。
- Java 收到 MCP 调用时校验：凭证有效、**该 Member Session 当前存在有效的 Activation 租约，且 `mb_lease.holder_worker_id = credential_worker_id`**（R24）。没有在执行中的 Turn 或旧进程残留调用一律拒绝，防止进程在 Turn 之外或换主后擅自写入。
- 成员被移除、撤权或会话被隔离时，凭证立即作废，Runner 同时结束对应进程。

---

## 8. 进程、会话与故障恢复

| 场景 | 处理 |
|---|---|
| 进程复用 | 一个活跃 Member Session 对应一个 opencode 进程。空闲超过阈值（如 15 分钟）回收进程；下次唤醒时重新启动，优先 `session/load` 恢复，不支持时新建会话并注入重建上下文 |
| 存活上报与进程崩溃 | Worker 按周期（`worker.alive.interval_seconds`，默认 10s）调用 `ReconcileService.ReportAlive` 上报存活与运行中的 Activation 列表（R20）。opencode 进程崩溃时 Runner 上报 Activation 为 `UNKNOWN`；由于 opencode 是本地进程，进程退出即代表 Turn 已中止，Java 对账后标为 `FAILED(retryable=true)`、`fencing_token+1`，待办 `attempt+1` 退避后退回 `READY`（R18、R20） |
| Runner 节点宕机 / 租约过期 | 依据 `ReportAlive` 判定（R20）：若租约过期且 Worker 失联或 running 列表无该 Activation，对账任务标 `FAILED(retryable=true)`、`fencing_token+1`、待办退回 `READY`，并按 [phase1-api.md §17](phase1-api.md) 终止映射读取 Redis 草稿快照落 `interrupted=true` 消息并发 `STREAM_ABORT`（R6）；若租约过期但 Worker 仍存活，则将该 Activation 放入 `ReportAlive` 响应的 `activation_ids_to_abort` 通知中止。重试的 Turn 上下文中会附带「上一轮中断」提示 |
| 重复执行防护 | 依靠 Mailbox 租约 + fencing（Java 架构 9.2 节）。同一 Member Session 同时只有一个进程在跑 Turn |
| 外部副作用 | opencode 在沙箱内执行命令；对外部系统的写操作原则上只能通过 Teams MCP 或受控连接器，避免不可对账的副作用 |

---

## 9. 隔离与安全

- 每个 opencode 进程运行在独立容器（或沙箱）中，只挂载该成员有权访问的 Task Workspace 目录；代码类任务使用独立 Git worktree 或 clone。
- 出网默认受限，仅放行 AI 网关、Teams MCP Server 和白名单地址。
- 容器内只有两类凭证：AI 网关的受限密钥、Teams MCP 的成员会话凭证。不放任何个人账号凭证。
- `bash` 等高风险工具默认 `ask`，由第 5 节的策略决定。
- 全部权限决策、MCP 调用、进程启停写审计。

---

## 10. Java 侧需要新增的能力

| 模块 | 新增内容 | 功能编号 |
|---|---|---|
| `agent`（新增模块） | Agent 定义 CRUD、版本、Provider 注册、能力声明 | AG-060 ~ AG-064 |
| `mailbox` | Activation 投影增加 `provider`、`provider_session_id`、`stop_reason`、`active_exec_ms`、`wait_duration_ms`、`yield_kind` | AG-010 |
| `grant` / `approval` | 异步 `PermissionService.RequestPermission` / `GetPermissionDecision`、控制流推送 `PERMISSION_DECIDED`、会话级「总是允许」记录、权限待办 | AG-065、AG-066 |
| `im` | 流式草稿帧（带 `draftId`/`attempt` 收敛）、`CompleteTurn` 落正式消息、`No-New-Hops` 打断围栏 | IM-043 |
| `context` | 结构化授权事实包（支持首次引导、增量与会话重建） | AG-008 |
| MCP Server | 成员会话级凭证、「有效租约」校验 | AG-067 |
| `admin` / `ops` | Runner 与进程状态查看（由 Worker 上报）、强制结束进程 | AG-068 |

---

## 11. 待验证事项

| 编号 | 事项 | 验证方式 |
|---|---|---|
| A1 | 选定 opencode 版本对 ACP 的支持范围：`loadSession`、HTTP 类型 MCP、`session/set_mode` | 搭建 PoC，跑完 initialize → new → prompt → cancel → load |
| A2 | opencode 的配置注入方式（模型、工具权限、指令） | PoC |
| A3 | `session/request_permission` 在 opencode 中覆盖哪些工具，与 opencode 自身权限配置的关系 | PoC |
| A4 | 单节点可承载的 opencode 进程数、冷启动耗时 | 压测 |
| A5 | opencode 长会话自动压缩的实测触发水位，以及 Worker 主动新建会话重建上下文的阈值标定（归属已明确：常规由 Provider 压缩，超限/隔离/无法 `loadSession` 时由 Worker 重建） | PoC + 压测 |

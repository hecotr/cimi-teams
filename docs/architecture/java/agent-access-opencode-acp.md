# Agent 接入设计：opencode + ACP（首期执行提供方）

> **文档定位**：说明首期如何把 opencode 作为 Agent 的底层执行提供方，通过 ACP（Agent Client Protocol）接入 Cimi Teams，以及 Java 侧需要承担的职责。\
> 日期：2026-12-06\
> 状态：**草案待评审**。ACP 方法名与字段以 ACP 官方规范为准；opencode 的配置注入方式、`session/load` 支持情况等需要按选定的 opencode 版本实测确认。\
> 相关文档：[Java 后端技术架构](backend-java-imple.md) · [Java 应用功能清单](backend-java-features.md) · [跨语言分层](../backend-implementation.md)

---

## 1. 结论

| 问题 | 结论 |
|---|---|
| 首期谁来执行 Agent | **opencode**，以 `opencode acp` 子进程方式运行 |
| 用什么协议驱动 | **ACP**：JSON-RPC 2.0，经 stdio 通信。Teams 一方是 ACP **Client**，opencode 是 ACP **Agent** |
| ACP Client 放在哪 | **Dispatch Worker 的 Runner 组件**（与 opencode 进程同机、同容器网络）。stdio 协议要求 Client 和 Agent 进程在一起，Java 不直接持有 opencode 进程 |
| Java 负责什么 | Agent 定义、执行提供方注册、Teams MCP Server、权限决策、上下文组装、流式输出转发与落库、执行投影、审计与预算 |
| 和 Harness 的关系 | 抽象为 **Agent Provider**。首期只实现 `OPENCODE_ACP`；`CIMI_HARNESS` 后续接入同一套 Java 契约，Java 代码不需要改 |

一句话：**Java 只认「Agent Provider 契约」，opencode 和 ACP 的细节全部封装在 Worker 的适配器里。**

---

## 2. 分工

```mermaid
flowchart LR
    subgraph Java[Java 模块化单体]
        DEF[Agent 定义 / Provider 注册]
        MB[Mailbox / Activation 投影]
        CTX[上下文组装]
        PERM[权限决策 PermissionService]
        MCP[Teams MCP Server]
        IM[IM 流式草稿 / 正式消息]
    end
    subgraph Worker[Dispatch Worker]
        RUN[Runner · ACP Client]
    end
    subgraph Sandbox[执行容器]
        OC[opencode acp 进程]
        WS[(Task Workspace 挂载)]
    end
    AIG[AI 网关]
    MB -- gRPC ClaimBatch / GetActivationContext --> RUN
    RUN -- stdio JSON-RPC (ACP) --> OC
    OC -- session/update --> RUN
    RUN -- StreamProgress / CompleteTurn --> IM
    OC -- session/request_permission --> RUN
    RUN -- PermissionService.Decide --> PERM
    OC -- MCP over HTTP --> MCP
    OC -- 模型调用 --> AIG
    OC --- WS
    DEF -- 渲染 opencode 配置 --> RUN
```

| 职责 | Java | Worker / Runner（ACP Client） | opencode（ACP Agent） |
|---|---|---|---|
| Agent 定义（模型、指令、工具权限策略） | **权威存储**、版本化 | 读取后渲染成 opencode 配置 | 按配置运行 |
| 进程生命周期 | — | 启动、复用、回收、崩溃重启 | — |
| ACP 会话 | 保存 `provider_session_id` 映射 | 调用 `session/new`、`session/load` | 维护会话历史 |
| 每次 Turn 的输入 | **组装上下文包**（已按权限过滤） | 转成 ACP ContentBlock，调用 `session/prompt` | 执行推理与工具 |
| 流式输出 | 转发到 IM 临时通道；结束时**落正式消息** | 把 `session/update` 归一化后推给 Java | 推送 `session/update` |
| 工具权限请求 | **按策略决定**，或转为真人待办 | 转发 `session/request_permission` 并回填结果 | 等待结果 |
| 协作动作（发言、建任务、提交产物） | **Teams MCP Server** 鉴权并执行 | — | 调用 MCP Tools |
| 取消 | 下发控制命令 | 调用 `session/cancel` | 停止当前 Turn |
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
| 进程崩溃 / 协议错误 | UNKNOWN → FAILED_RETRYABLE | 见第 8 节 |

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

## 5. 权限决策

opencode 在执行需要授权的工具（例如执行命令、修改文件）时，会向 Client 发 `session/request_permission`，附带工具调用信息和可选项（`allow_once`、`allow_always`、`reject_once`、`reject_always`）。

```mermaid
sequenceDiagram
    participant OC as opencode
    participant R as Runner
    participant J as Java PermissionService
    participant H as 真人
    OC->>R: session/request_permission(toolCall, options)
    R->>J: gRPC Decide(activationId, toolCall)
    alt 策略直接允许 / 拒绝
        J-->>R: allow_once / reject_once
    else 需要人工
        J->>H: 生成真人待办（审批卡片）
        H-->>J: 批准 / 拒绝
        J-->>R: 决定
    end
    R-->>OC: outcome(selected optionId)
```

| 规则 | 说明 |
|---|---|
| 决策顺序 | 平台禁止项 → Agent 定义的 `tool_policy` → 协作定义的策略 → 已有的「本会话总是允许」记录 → 都不命中则转人工 |
| `allow_always` | 只在**当前 Member Session** 内生效，记录在 Java，可随时撤销；不会写成全局放行 |
| 人工等待 | 生成真人待办，带超时（默认 10 分钟）；超时视为 `reject_once`。等待期间 Turn 仍占用进程，所以超时不宜过长 |
| 审计 | 每次决策记录：工具、参数摘要、决策来源、决策人 |

---

## 6. 流式输出映射

| ACP `session/update` 类型 | 归一化事件（gRPC StreamProgress） | IM 帧 |
|---|---|---|
| `agent_message_chunk` | `TEXT_DELTA` | `STREAM_DELTA` |
| `agent_thought_chunk` | `THOUGHT_DELTA` | 默认不展示给普通成员，执行详情页可看 |
| `tool_call` | `TOOL_START(toolCallId, title, kind)` | `STREAM_TOOL(status=running)` |
| `tool_call_update` | `TOOL_UPDATE(toolCallId, status, 摘要)` | `STREAM_TOOL(status=completed/failed)` |
| `plan` | `PLAN(entries)` | `EPHEMERAL(kind=PLAN)`，在成员状态面板展示 |
| 其他（命令列表、模式变更等） | 忽略或仅记录 | — |

Turn 结束时 Runner 把累积的 `agent_message_chunk` 文本作为最终输出，调用 `CompleteTurn`，由 Java 写入 `AGENT_OUTPUT` 正式消息（是否自动落为消息由 Agent 定义配置，默认开启）。Agent 也可以在 Turn 中主动调用 MCP `post_message`，这类消息直接是正式消息。流式草稿的协议见 [Java 架构 8.7 节](backend-java-imple.md#j08)。

---

## 7. 上下文注入与 Teams MCP

**首次 Turn（会话新建时）** 的 prompt 包含：

1. 团队协作说明（协作定义中的自然语言部分）。
2. 该成员的角色与职责。
3. Teams MCP Tools 的使用约定，例如「需要其他成员处理时用 `post_message` 并 @ 对方」「完成后用 `submit_for_acceptance` 提交」。
4. 当前任务目标与状态。
5. 触发本次唤醒的消息或事件。

**后续 Turn** 只注入增量：触发消息、该成员消费游标之后的相关消息、任务状态变化、新的共享上下文摘要。全部由 Java `GetActivationContext` 组装并按权限过滤。

**Teams MCP 鉴权**：

- `session/new` 时注入的 MCP 凭证是**成员会话级凭证**（绑定 member_session，而不是单个 Turn），因为 ACP 会话中途无法替换 MCP 配置。
- Java 收到 MCP 调用时校验：凭证有效，**并且该 Member Session 当前存在有效的 Activation 租约**。没有在执行中的 Turn 时，MCP 调用一律拒绝，防止进程在 Turn 之外擅自写入。
- 成员被移除、撤权或会话被隔离时，凭证立即作废，Runner 同时结束对应进程。

---

## 8. 进程、会话与故障恢复

| 场景 | 处理 |
|---|---|
| 进程复用 | 一个活跃 Member Session 对应一个 opencode 进程。空闲超过阈值（如 15 分钟）回收进程；下次唤醒时重新启动，优先 `session/load` 恢复，不支持时新建会话并注入重建上下文 |
| 进程崩溃 | Runner 上报 Activation 为 UNKNOWN。由于 opencode 是本地进程，进程退出即代表 Turn 已中止，**不存在外部仍在执行的情况**，Java 对账后转为 FAILED_RETRYABLE，待办退回 READY |
| Runner 节点宕机 | 租约过期后由 Java 对账任务处理，逻辑同上。注意：Workspace 中可能留下部分修改，重试的 Turn 上下文中会附带「上一轮中断」提示 |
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
| `mailbox` | Activation 投影增加 `provider`、`provider_session_id`、`stop_reason` | AG-010 |
| `grant` / `approval` | `PermissionService.Decide`、会话级「总是允许」记录、权限待办 | AG-065、AG-066 |
| `im` | 流式草稿帧、`CompleteTurn` 落正式消息 | IM-043 |
| `context` | 首次 Turn 引导上下文、重建上下文 | AG-008 |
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
| A5 | 长会话的上下文压缩由 opencode 自己处理还是由 Teams 主动新建会话 | PoC + 评审 |

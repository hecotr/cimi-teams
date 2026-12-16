# Cimi Teams 技术架构设计

> **总体架构决策基线**\
> 日期：2026-12-06（补充产品评审与试点契约，架构基线 2026-12-03，配图整合 2026-12-04）\
> 适用范围：Cimi Teams 原生协作平台第一阶段及后续演进  
> 面向对象：架构负责人、模块负责人、产品、研发、测试及平台运维  
> 依据：既有[《Cimi Teams 产品蓝图及规划》](../product/blueprint.md)、《Cimi Teams 技术架构设计与待议专题》及后续逐专题讨论结论。

## 文档说明

本稿是总体架构设计，而非已上线系统的说明书。它将前一版待议的系统边界、运行配置、路由、任务、Hooks、事件、身份、Workspace、可靠性、资源调度、观测和部署方向统一收敛为研发设计基线。此前文档中的 Semi-Pack / Cimi Ship 统一更名为 **Cimi Pack**，指同一产品；旧 Matrix AgentTeams 保留并行，新版 Cimi Teams 独立建设。

- **已确认**：双方已明确认可的架构方向与产品边界，作为模块设计约束。
- **建议**：为落地提出的具体规则、命名、状态、接口及测试方法，尚需专项评审。
- **待验证**：需核对现有系统真实能力或进行技术选型、实验、压测后确定。
- **后续**：非首版核心目标，保留演进接口。

本稿所有示例 ID、配置数值、资源规模及业务场景均为示意；没有对源码、生产部署或连接器实现进行实测。Mermaid 图可在支持 Mermaid 的 Markdown 阅读器中渲染。第一阶段包含已经确认的核心能力，内部实施批次及 P0/P1/P2 为建议，不是承诺日期或人员安排。


### 配图阅读说明

本文包含 23 章技术正文、19 个 Mermaid 图、架构决策记录（ADR）、研发专题和验收用例，并在相关小节提供 24 张 AI 配图及讲解注释。图片用于讲解目标架构，并非上线证明；**正文及 Mermaid 技术定义优先于图片**。图片中未确认的产品选型、效率/SLA 指标、UI、阶段和部署数量均为示意，不纳入架构承诺。第 10 张使用最终重绘版，仍有分支箭头偏差，按第 7.2 节状态机理解。

Markdown 使用同级 `images/` 目录中的配图。[可视化讲解](design-guide.html) 内嵌图片，可离线阅读、放大和检索。

## 目录

1. [定位、目标和设计原则](#s01)
2. [系统边界与总体架构](#s02)
3. [领域模型、协作定义与会话](#s03)
4. [Collaboration Engine 与协作循环](#s04)
5. [消息、Router 与双路径响应](#s05)
6. [Member Mailbox 与唤醒引擎](#s06)
7. [共享任务中心与验收](#s07)
8. [Event Engine 与动态事件订阅](#s08)
9. [Hook Engine 与生命周期门禁](#s09)
10. [Agent 接入与动态能力注入](#s10)
11. [共享上下文与长历史工程](#s11)
12. [执行身份与连接器授权](#s12)
13. [共享 Workspace 与正式产物](#s13)
14. [协作治理、资源与调度](#s14)
15. [分布式一致性、可靠性与执行控制](#s15)
16. [端到端可观测性与评估](#s16)
17. [Cimi Pack 集成契约](#s17)
18. [服务划分、部署与基础设施](#s18)
19. [端到端案例](#s19)
20. [实施路线图与技术专题清单](#s20)
21. [验收、测试与风险](#s21)
22. [ADR 架构决策记录](#s22)
23. [术语表与交付要求](#s23)

<a id="s01"></a>
## 1. 定位、目标和设计原则

### 1.1 一句话定位

<a id="fig01"></a>

![图 01 · 产品定位](images/01.png)

**图 01｜产品定位**

**讲解重点：**Teams 是 Business Harness，负责让人和多个 Agent 共同完成工作；Harness 执行单个 Agent 的 Turn；Pack 管理业务目标与最终验收。

**案例：**Pack 发起连接器改造，Teams 组织研发，Harness 执行代码与测试。

**阅读校正：**这是目标架构，而不是当前已上线能力；Team 是逻辑组织，不是常驻进程。


**Cimi Teams 是面向人和多 Agent 的原生协作控制面（Business Harness），基于共享任务、上下文、事件、规则与资源组织协作，并复用 Cimi Harness 的 Agent 执行能力。**

Cimi Harness 解决 Agent 如何运行；Cimi Teams 解决多个 Agent 和人如何共同把一件事情做完；Cimi Pack 解决业务项目和任务如何被组织、发起和交付。

Team 是逻辑协作组织，不是一个执行容器，不是一个常驻 Agent，也不是一个固定工作流。Agent 只在实际执行 Turn 时占用运行槽位；Sandbox 生命周期独立。Teams 本身仍会消耗路由、模型快速回答、数据库、消息、存储等资源，需要治理，不能理解为完全零成本。

### 1.2 首期目标与非目标

| 首期目标 | 首期非目标 |
|---|---|
| Cimi Pack 可直接委托项目内已启用、已授权的团队配置版本，形成业务验收闭环 | Team Hub 面向全企业的独立发布、分享市场及 Team as Agent 对外调用 |
| 支持一个人 + 多 Agent、多人 + 多 Agent 的公共协作 | 成员私聊、动态创建 Agent、自主招募、嵌套 Team、跨 Team 自动编排 |
| 既有 Agent Hub 成员按需接入；支持人工创建、增删、复用团队 | 重写 Agent Runtime 或复制 Harness 的物理资源调度、会话管理和模型调用机制 |
| 统一内核支持中心化、去中心化、圆桌、阶段化等策略 | 固化 N1–N5 为唯一的业务流程，或先建设传统通用 BPM 平台 |
| 共享任务、动态 Hooks 和订阅、协作规则、共享文件、身份与资源授权 | 自建完整 OAuth/IAM、实时协同编辑器或新的对象存储 |
| 按需唤醒、快速响应、可靠状态、故障恢复、链路追踪 | 保证任意外部系统副作用天然 exactly-once；首版完整智能评估与异构 Agent 运行环境 |

### 1.3 十项总体原则（已确认）

1. 原生独立建设，不依赖 Matrix；旧系统并行运行，迁移与退出另行验证。
2. 业务控制面、协作控制面、Agent 执行面分离；权威事实唯一归属。
3. 无状态服务、状态外置、事件驱动、局部有序与全局并行。
4. Team Definition 定义谁协作，Collaboration Definition 定义怎样协作；运行时快照与显式调整结合。
5. 系统掌握确定性规则和状态，Agent 在规则内自主决策；所有动作由服务端校验。
6. Agent 无侵入接入；动态注入 MCP Tools、Skills、协作上下文，默认复用成员 Session。
7. 共享信息不共享模型窗口；公共消息不等于广播执行，不等于公共数据授权。
8. 团队级授权为默认，个人授权为补充；最小权限、逐次鉴权、权限撤销实时生效。
9. 共享工作空间与执行容器分离，正式交付与工作中间文件分离。
10. 先做可用、可控、可恢复、可追踪的闭环，再扩展智能化和外部生态。

### 1.4 既有能力与依赖核对

| 能力 | 当前讨论中的事实 | 本项目要求 |
|---|---|---|
| Agent Runtime Gateway | 已有上下文组装、槽位感知调度、排队；支持 Tools、Skills、Context 动态注入 | 复用；核对注入有效范围、异步反馈与幂等请求契约 |
| Agent Runtime | 无状态，按 Turn 执行，已有模型/工具/Sandbox 重试方向 | 不直连 Pod；核对执行状态查询、控制和事件语义 |
| Agent Hub / Skills / MCP | 已有资源及 Agent 定义管理 | 成员从 Hub 选择，协作 Tools 与 Skills 由 Teams 提供 |
| Sandbox | Docker，现有 Session 复用、回收及 Warm Pool 能力 | 核对跨节点挂载、读写隔离及租约；不假定支持实时权限撤销 |
| 文件管理 | `publishArtifact` 发布成果，底层 S3 | 正式产物复用；补齐发布幂等、版本引用和权限契约 |
| 连接器 | 可连接外部系统，部分采用 Skills + CLI 方式 | 需验证独立读取接口、服务身份及细粒度网关；无安全路径则禁用共享个人连接器 |
| AI 网关 | 模型访问公共能力 | Fast Path/Router 直接调用模型，不经过完整 Runtime Turn；额度需配套 |
| 执行控制 | 历史讨论中 Steer、同一 Turn 内检查点问答尚未支持 | 不假定已实现；首期可排队或安全停止后续跑，具体能力核对 |
| 可观测 | 现有 Runtime 观测，Gateway 全链路能力需补齐 | 跨系统关联 Trace，开放数据出口，现有能力复用 |

<a id="s02"></a>
## 2. 系统边界与总体架构

### 2.1 三层职责

<a id="fig03"></a>

![图 03 · 三大平台职责与系统边界](images/03.png)

**图 03｜三大平台职责与系统边界**

**讲解重点：**Pack、Teams、Harness 各自维护权威事实，通过委托、执行请求与事件反馈衔接，避免双写。

**案例：**项目负责人从 Pack 选择已启用且已授权的团队。Teams 提交协作验收记录，Pack 的业务负责人验收具体交付版本。

**阅读校正：**首版人工选择已有 Agent，动态引入能力不意味着允许 Agent 自主招募或创建成员。


```mermaid
flowchart TB
    P["Cimi Pack · 业务控制面<br/>项目 / 业务 Task / 业务验收"]
    T["Cimi Teams · 协作控制面<br/>Team / Team Session / 动态任务 / 事件与规则"]
    G["Agent Runtime Gateway<br/>上下文组装 / 执行路由 / 排队与槽位"]
    R["Agent Runtime · 执行面<br/>Agent Loop / 模型 / 工具"]
    X["公共能力<br/>Agent Hub / Sandbox / Skills / MCP / 记忆 / 知识 / 文件 / 连接器 / AI 网关"]
    P <-->|"委托 / 协作进度 / 交付结果"| T
    T <-->|"执行请求 / 事件反馈"| G
    G <--> R
    R <--> X
    G <--> X
    T -->|"快速模型调用 / 授权资源访问"| X
```

| 系统 | 拥有的权威事实 | 不承担的职责 |
|---|---|---|
| Cimi Pack | 业务任务、业务目标、项目成员、业务审批和最终业务验收 | 不复制 Teams 内部动态任务图、Mailbox、执行循环；不直接修改 Teams 内部任务表 |
| Cimi Teams | Team、定义版本、协作会话、协作任务、消息、事件订阅、审批门禁、协作权限、调度决策 | 不决定 Runtime Pod，不管理完整单 Agent 会话历史，不持有裸连接器凭证 |
| Cimi Harness | Agent 定义及资源、Session / Turn 执行事实、模型/工具调用、Runtime 槽位和 Sandbox 资源 | 不成为业务任务或协作任务的权威状态来源 |
| 文件管理及外部系统 | 正式文件版本、外部数据和对应访问权限 | Teams 通过授权接口访问，不把外部权限复制成不受控内部权限 |

第一阶段每个 Pack 业务任务由一个 Team 承接。首次委托建立独立 Team Session、根协作任务与配置快照。同一 Team 可承接多个隔离的业务任务。Pack 记录最终业务验收，Teams 记录内部协作验收。已交付版本被 Pack 退回时，在同一业务任务和 Team 下关联后续返工委托，详见第 17.2 节。

### 2.2 逻辑架构

<a id="fig02"></a>

![图 02 · 总体技术架构全景](images/02.png)

**图 02｜总体技术架构全景**

**讲解重点：**接入定义、协作引擎、执行调度和共享资源构成 Teams 的逻辑控制面，底层执行统一走 Harness Gateway。

**案例：**任务委托进入 Teams 后，Loop 推进任务，Activation 发起 Turn，执行结果通过事件返回。

**阅读校正：**连接器网关的细粒度控制仍需专项改造；逻辑模块不等于独立微服务，基础设施产品未选定。


```mermaid
flowchart TB
    subgraph U[应用层]
        P[Cimi Pack]
        UI[Teams UI / 管理入口]
        EXT[外部系统 · 后续接入]
    end
    subgraph T["Cimi Teams · Business Harness"]
        API[Teams API / MCP Server]
        DEF[Team Manager / Collaboration Definition / Session Manager]
        MSG[Message Service]
        ROUTER[Collaboration Router]
        FAST[Fast Responder]
        LOOP[Collaboration Loop / Controller]
        ENG[Policy / Stage / Task / Hook Engine]
        EVT[Event Engine / Subscriptions]
        MAIL[Member Mailbox]
        ACT[Activation Engine / Execution Adapter]
        GUARD[Collaboration Guard]
        CTX[Context Center / Context Resolver]
        WS[Workspace Manager / Artifact Center]
        AUTH[Execution Context / Resource Grants]
        OBS[Audit / Observability / Reconciliation]
        API --> DEF
        API --> MSG --> ROUTER
        ROUTER --> FAST
        ROUTER --> LOOP
        LOOP <--> ENG
        ENG <--> EVT
        ROUTER --> MAIL
        EVT --> MAIL
        LOOP --> MAIL --> ACT
        FAST --> CTX
        CTX --> ACT
        WS --> CTX
        GUARD -.-> ROUTER
        GUARD -.-> LOOP
        GUARD -.-> ACT
        AUTH -.-> API
        AUTH -.-> ACT
        OBS -.-> EVT
        OBS -.-> ACT
    end
    P <--> API
    UI <--> API
    EXT -.-> API
    subgraph H[Cimi Harness]
        G[Agent Runtime Gateway]
        R[Runtime / Agent Loop]
        RS[Sandbox / 资源服务]
        CG[Connector Authorization Gateway · 需补齐]
        AG[AI 网关]
        FM[文件管理 / publishArtifact]
        G <--> R
        R --> RS
        R --> CG
        R --> FM
    end
    ACT <--> G
    FAST --> AG
    ROUTER --> AG
    CTX --> CG
    WS <--> FM
    subgraph D[持久化基础设施]
        DB[(权威状态数据库)]
        MQ[可靠事件总线]
        FS[(共享文件系统)]
        S3[(S3 / 对象存储)]
        CACHE[(缓存)]
    end
    DEF --> DB
    ENG --> DB
    MAIL --> DB
    EVT <--> MQ
    EVT --> DB
    CTX --> DB
    WS --> FS
    FM --> S3
    FAST --> CACHE
```

组件为逻辑职责，不表示每个都独立部署。Guard、Policy、授权、观测等是横切能力，不只在图中箭头处生效。Fast Path 的外部资源访问只能使用受控、已授权接口。

### 2.3 模块责任清单

| 模块 | 职责 | 关键输出 |
|---|---|---|
| Teams API / Team Manager | 接入、团队与成员管理、资源授权、配置校验 | Team、成员关系、内部 API |
| Collaboration Definition / Session Manager | 协作策略、配置版本、运行快照、成员 Session 映射 | 运行时协作配置、会话关联 |
| Message Service | 公共消息、@、来源、引用、顺序与可见范围 | Message、结构化消息事件 |
| Router / Fast Responder | 选择 No Action / Fast / Slow，快速回答，选择候选成员 | 路由决定、快速响应、唤醒请求 |
| Collaboration Loop / Controller | 解释输入、协调策略、推动状态和动作 | 受控协作动作及事件 |
| Policy / Stage / Task Engine | 权限与规则、阶段门、任务图、依赖、验收 | 权威任务与阶段状态 |
| Hook Engine | 多层 Hooks、运行注册、同步门禁和异步扩展 | Hook 执行记录及恢复状态 |
| Event Engine | 事件存储、匹配、订阅与可靠分发 | 结构化事件、投递记录 |
| Mailbox / Activation / Adapter | 成员待办、批量消费、优先级与 Gateway 适配 | 执行请求、状态反馈 |
| Collaboration Guard | 防循环、预算、并发、进展、干预 | 准入结果、限额状态、告警 |
| Context Center / Resolver | 共享消息摘要、事实、外部引用、增量注入 | 版本化共享上下文 |
| Workspace / Artifact Center | 共享目录、读写隔离、版本、发布与交付 | Workspace 引用、Artifact 版本 |
| Execution Identity / Grants | Team 权限主体、个人委托、权限解析与审计 | 受限授权上下文 |
| Observability / Recovery | 追踪、指标、故障恢复、对账、人工干预 | 运行记录、恢复及告警 |

<a id="s03"></a>
## 3. 领域模型、协作定义与会话

### 3.1 领域对象

<a id="fig04"></a>

![图 04 · 核心领域模型](images/04.png)

**图 04｜核心领域模型**

**讲解重点：**Team 与 Collaboration Definition 独立维护；启动 Team Session 时组合版本快照。每个成员在当前协作会话中复用独立的 Harness Session。

**案例：**同一场销量讨论分别交办退货分析和报表修订。原消息关联两项任务，各自保存授权材料、运行会话和验收人。

**阅读校正：**图中子团队成员、Definition 与 Team 的固定基数和 Session 必有 Task 均不作为约束；首版不支持嵌套 Team，普通讨论可无 Task；Turn 归属 Agent Session。


| 对象 | 含义与归属 |
|---|---|
| Team / Team Definition | 可复用的成员组织、角色、资源和协作权限；不是进程 |
| Team Member | Team 内独立成员身份；Human 或 Agent；引用用户或 Agent Hub Agent ID |
| Collaboration Definition | 独立、可版本化的协作规则；包含自然语言协作说明、可选阶段、策略、Hooks 与约束 |
| Team Session | 普通讨论可以没有根任务。首次业务委托或一次新任务创建独立任务会话，保存配置快照、消息和成员会话关联 |
| Collaboration Task | 根协作目标、状态、完成条件、验收与工作空间 |
| Subtask | 动态任务图节点，记录当前执行者、依赖、验收规则或验收人。根任务另保留业务负责人 |
| Member Session | Team Session 内成员与 Harness Session 的映射；Agent 的实际历史仍由 Harness 持有 |
| Activation / Turn | 唤醒请求及实际 Agent 执行；一个任务可关联多次 Turn，一个 Turn 可处理一批相关协作消息 |
| Message / Event / Subscription / Hook | 对话、结构化事实、订阅关系和生命周期约束；分开持久化 |
| Execution Context / Resource Grant | 执行授权上下文、资源/操作/成员/时效/可见范围的授权关系 |
| Workspace / Artifact / Referenced Resource | 工作文件空间、正式产物版本、外部引用资源 |
| Collaboration Trace | 一次触发及其多个因果分支，关联任务、事件、Activation 和 Harness Trace |
| 来源消息与任务关联 | 将一场讨论中的消息和选定材料版本关联到一个或多个独立任务，分别校验来源与目标受众 |
| 真人待办 | 记录需要谁处理哪件事、针对的版本、时限、升级人与决定。群聊、工作台与 Pack 可显示同一事实 |

```mermaid
flowchart LR
    T[Team] --> M[Team Members]
    T --> S1[Team Session A · 普通讨论]
    T --> S2[Team Session B · 任务一]
    T --> S3[Team Session C · 任务二]
    D[Collaboration Definition · 版本] --> S2
    D --> S3
    S2 --> SNAP[运行配置快照]
    S2 --> TASK[根协作 Task]
    TASK --> SUB[动态子任务图]
    S2 --> MS[Member Session Mapping]
    M --> MS
    MS --> HS[Harness Session]
    HS --> TURN[多个 Turn]
    S2 --> W[Task Workspace]
    TASK --> ART[Artifact / 验收]
```

普通讨论可长期存在。用户从消息选择「新建任务」或「关联已有任务」，在有权访问的目标项目和任务中确认目标、负责人及选定的消息、附件版本。新建任务使用独立任务会话、Workspace 和授权范围。来源讨论与多个任务保存双向引用，回到原消息的任务卡只显示查看人可见的字段。普通进度查询走 Fast Path。临时 Team 归档与再打开仍需专项设计。

### 3.2 Team 与 Collaboration Definition 解耦（已确认）

Team 定义谁可以参与；Collaboration Definition 定义如何协作。用户选择已有 Agent，系统自动建立 Team Member ID，流程引用具体 member，而不是直接绑定 Agent Hub 全局 ID。首版不额外引入一套抽象业务角色映射系统；跨 Team 复用协作定义需要显式成员重映射。Leader、审批人、管理员等职责/权限仍必须存在。

协作定义可表达：

- 自然语言协作说明（可理解为 TEAM.md 类指令），包括目标、分工、沟通规范、何时请求帮助和结束标准。
- 可选结构化阶段及进入/退出条件；没有阶段时仍可动态协作。
- 响应模式、定向唤醒规则、保守/激进程度、成员自治权限。
- 事件订阅、Hooks、完成条件、授权约束、资源预算和异常处理策略。

以下仅为配置概念示例，不是最终 API 或 DSL：

```yaml
team: ai-platform-dev
collaboration_definition: engineering-review@3
mode: centralized
response_policy: conservative
members:
  - member: lead
    agent_ref: agent-hub-leader
  - member: architect
    agent_ref: agent-hub-architect
stages:
  - name: design
    exit_gate: [design_artifact_exists, authorized_review_passed]
  - name: implementation
    autonomy: delegated
policy:
  allow_task_creation: authorized_members
  allow_dynamic_hooks: true
  default_identity: team
```

### 3.3 配置版本与运行时变更（已确认方向）

| 变化 | 默认处理 |
|---|---|
| 修改 Team 或 Collaboration Definition | 新会话使用最新已确认版本；在途会话继续使用运行快照 |
| 显式调整在途成员/策略/阶段规则 | 授权、影响检查、版本化记录，必要时暂停相关任务再生效 |
| 权限撤销、成员移除、服务账号停用 | 安全规则实时重新校验，不受旧快照保护 |
| 更换底层 Agent | 不自动继承旧 Agent 私有历史、Sandbox 或凭证；明确迁移及新建 Session |
| 动态注册 Hook 或订阅 | 属于运行实例受控扩展，不直接修改长期 Collaboration Definition |

运行快照不是权限快照；已进入执行的操作可能无法撤回，必须限制后续访问、处理在途 Turn 并记录异常。具体运行变更的原子边界、版本冲突与回退策略待详细设计。

### 3.4 成员 Session（已确认）

同一 Team Session 内，同一成员默认复用一个 Harness Session，每次唤醒发起新 Turn；同一 Session 串行，跨成员、跨 Session、跨 Task 并行。需要独立上下文时显式新建 Session，智能选择后续支持。同一 Agent 在不同 Team Session 使用不同 Session。新 Session 不自动继承旧私有 Sandbox 文件，应从共享 Workspace 或正式产物引用恢复。

成员等待审批、依赖、事件时结束当前 Turn，不常驻轮询。Sandbox 保留、回收、复用按 Harness 策略，Teams 不用等待来占用执行槽位。

> **一期显式例外（R22）**：上文约束的是 **Teams 层面的等待**（任务依赖、外部事件、协作待办）。**Turn 内的工具审批属于 Harness 层面的等待**：一期执行提供方为 opencode（走 stdio 协议），工具审批发生在 Turn 内部，必须保持进程在线等待（见 [agent-access-opencode-acp.md §5](java/agent-access-opencode-acp.md)）。因此一期在工具审批等待期间**继续持有租约**以保证会话串行，但**不计入 `maxConcurrentTurnsPerTeam`**（不占用团队执行槽位），只计入 Worker 的物理进程上限。**退出条件**：接入 CimiHarness 的 `YIELD_SUSPEND` 之后，回到本节原始语义（审批等待即让出 Turn 并释放租约与容器算力）。

会话复用还取决于有效资源范围与结果受众。若旧历史含已撤权或当前受众不可见的材料，将旧映射隔离，从当前许可事实、产物引用和待处理工作重建成员会话。历史披露按原审计记录保存，迟到结果在发布时按当前授权复核。

<a id="s04"></a>
## 4. Collaboration Engine 与协作循环

### 4.1 同一协作内核，不同协作策略

<a id="fig05"></a>

![图 05 · 多种协作模式](images/05.png)

**图 05｜多种协作模式**

**讲解重点：**中心化、去中心化、临时组队、圆桌讨论和可配置阶段流程共用任务、事件与执行机制；保守/激进是独立的唤醒策略。

**案例：**研发交付使用 Leader 协调，方案评审使用圆桌讨论，阶段门可由用户定义。

**阅读校正：**首版临时组队仍由人选择成员；阶段化、自定义流程不能被理解为仅四种固定模式。


| 模式 | 如何协作 | 系统约束 |
|---|---|---|
| 中心化 | Leader 规划、派工、汇总、决定是否需要其他成员 | 不要求每个事件经过 Leader；状态不只存在其 Session |
| 去中心化 | 授权成员自主认领、分配、创建任务和直接讨论 | 防重复领取、依赖环、权限与资源限制 |
| 一线开团 / 临时组队 | 人工组装已有成员并设置协作模式 | 首版不自动招募、不动态创建 Agent |
| 圆桌 / 相互讨论 | 根据参与者、响应策略、讨论目标和收敛条件进行多轮协作 | 发言频控、守卫预算、终止规则 |
| 阶段流程 | 系统控制阶段门，阶段内成员可自主组织任务 | Hooks、审批、验收不得绕过 |
| 自定义 | 自然语言规则与可选结构化流程组合 | 配置需校验、授权、版本化，不直接执行不可信文本 |

保守/激进是响应积极程度，不是协作组织模式。以上模式共享 Task、Event、Mailbox、Policy 等基础能力，首版用统一机制实现核心场景，不承诺复杂插件市场或所有模式达到同等成熟度。

### 4.2 Collaboration Loop（已确认）

<a id="fig06"></a>

![图 06 · Collaboration Loop 核心协作引擎](images/06.png)

**图 06｜Collaboration Loop 核心协作引擎**

**讲解重点：**事件到达后读取权威状态，先使用确定性规则，必要时调度 Agent 做智能决策，再校验并持久化动作及后续事件。

**案例：**设计完成事件直接解锁开发任务；安全风险需要智能分析时才唤醒评审 Agent。

**阅读校正：**循环是事件驱动的逻辑过程，不是常驻进程，也不要求每个事件都由 Leader 或模型处理；长期知识沉淀属后续增强。


Collaboration Loop 是事件驱动的逻辑循环，不是永久运行的进程或单个大模型循环。一次事件或命令驱动有限的系统决策或 Agent 决策，持久化结果后释放工作线程，等待后续事件。

```mermaid
flowchart TD
    IN[消息 / 任务 / 结构化事件] --> LOAD[加载权威状态、运行配置、权限]
    LOAD --> RULE{确定性规则能决定?}
    RULE -->|是| SYS[依赖、阶段、订阅、权限等系统判定]
    RULE -->|否| AG[调度指定 Agent 进行规划或判断]
    AG --> PRO[Agent 提议协作动作]
    SYS --> CHECK[Policy / Guard / 门禁校验]
    PRO --> CHECK
    CHECK -->|允许| WRITE[提交状态与 Outbox 事件]
    CHECK -->|拒绝或等待| HOLD[持久化原因、待办或等待条件]
    WRITE --> DIS[发布事件 / 分发到 Mailbox / 通知]
    DIS --> END[本次循环结束]
    HOLD --> END
    END -. "下一次独立事件" .-> IN
```

系统处理任务依赖、状态机、权限、阶段门、订阅和预算；Agent 处理需要理解语义的目标拆解、冲突处理、专业判断、内容生成。Agent 可以建议动作，不能越权提交状态。Teams 原生自建轻量协作引擎，不引入传统工作流引擎为强依赖；可靠消息、数据库、缓存、调度基础设施可复用。

### 4.3 阶段引擎与策略引擎

Stage Engine 管理可选阶段及当前阶段状态。Policy Engine 管理允许的成员动作、触发规则、门禁和权限决策。阶段内任务可以动态增加；阶段退出检查必需任务和产物是否达标、审批是否有效、阻塞 Hooks 是否通过。无阶段定义时根任务及动态任务图照常推进。

建议阶段状态包括未进入、进行中、等待门禁、已通过、失败/取消；回退需要显式授权和影响分析。阶段流转与动态任务修改均通过服务端校验。N1–N5 仅作为研发业务例子，不成为平台硬编码状态。

<a id="s05"></a>
## 5. 消息、Router 与双路径响应

### 5.1 公共通信

首版只有公共团队消息。人和 Agent 以各自成员身份发言，@ 表示指定触发对象而不是私信。Message Service 维护原文、发送者、所属 Team Session、引用、真实 @ 元数据、消息顺序与来源。消息本身是共享信息；事件可以驱动协作；Activation 才是实际执行请求。三个对象不能混同。

### 5.2 Collaboration Router（已确认方案 B）

独立逻辑 Router 统一判断是否响应、选择路径和成员；不为每个候选 Agent 都启动一次判断。优先确定性规则（显式 @、已授权规则、关键词、Leader 默认配置），不确定时才调用轻量模型，输入成员职责、近期公开上下文和消息意图。目标 Agent 被唤醒后仍可自主判断是否需公开发言或行动。结构化事件已有明确订阅时直接匹配，不经过智能 Router；最终都受 Guard、权限、Mailbox 与 Activation 约束。

| 输入 | 保守响应 | 激进响应 |
|---|---|---|
| 明确 @ 成员 | 按权限与规则唤醒 | 同左 |
| 关键词、订阅、任务委派 | 命中时唤醒 | 同左 |
| 普通真人讨论 | 默认静默 | 按意图和相关性判断参与者 |
| 多 Agent 自动讨论 | 仅必要回复 | 可积极参与，必须频控和防循环 |
| 已配置 Leader 默认响应 | 按中心化策略处理 | 按策略并结合相关性 |

建议处理真实结构化 @ 而非引用文本中的 @，禁止把普通对话自动当成外部业务操作授权。记录路由理由、模型版本、规则版本、输入引用和目标成员，不记录或依赖不可审计的模型私有推理过程。

### 5.3 No Action / Fast Path / Slow Path（已确认）

<a id="fig07"></a>

![图 07 · Collaboration Router 与双路径架构](images/07.png)

**图 07｜Collaboration Router 与双路径架构**

**讲解重点：**No Action 仅记录；Fast Path 由 Teams 自身根据授权事实快速回答；Slow Path 经 Loop、Mailbox 和 Activation 调度 Harness。

**案例：**开发过程中用户问进度，Teams 直接查询任务状态；需要修改代码则进入 Slow Path。

**阅读校正：**图中 Fast Path 的单 Agent 调用表述不准确：正式方案不新建 Agent Turn/Session、不使用 Sandbox、只读为主；两路独立额度，确定性订阅不必经过智能路由。


```mermaid
flowchart TD
    M[公共消息] --> R[Collaboration Router]
    R --> N[No Action · 仅保存]
    R --> F[Fast Path · Teams Fast Responder]
    R --> S[Slow Path · Collaboration Loop]
    F --> C[授权的共享事实 / 只读查询 / 轻量模型]
    C --> AN[以 Teams 助手身份回答]
    C -->|信息不足且需要执行| S
    S --> MB[Member Mailbox]
    MB --> A[Activation Engine]
    A --> G[Harness Gateway / Agent Turn]
    E[结构化事件] --> EM[Event Matcher]
    EM --> MB
```

| 路径 | 场景 | 执行边界 |
|---|---|---|
| No Action | 人之间讨论、无需响应通知 | 保存消息，不产生 Agent Turn |
| Fast Path | 查询任务/成员状态、共享决策、产物位置、简短总结、普通问答 | Teams 自身提供，不创建独立 Agent Session；规则或 AI 网关轻量模型，只读为主，无 Sandbox、无业务副作用 |
| Slow Path | 专业分析、复杂任务、外部业务执行、需要修改任务或调度 Agent | 走 Collaboration Loop 和 Harness；可只调度一个成员，也可多 Agent 协作 |

Fast Responder 不是 Leader，不复用可能被长任务占住的 Leader Session。两条路径独立并发与预算；Slow Path 工作时仍可查询真实进度。Fast Path 无足够已授权事实时可转 Slow Path，不猜测完成比例。快速确认已受理只表示持久化成功，不表示任务已执行或成功；Fast Responder 也不能代表某个 Agent 伪造发言。

建议 Fast Path 回答默认不作为自动唤醒源；需要触发下一动作时形成受控事件。路由超时、模型不可用或低置信时优先确定性降级、请求补充或转 Slow Path，不默认广播所有 Agent。

<a id="s06"></a>
## 6. Member Mailbox 与唤醒引擎

### 6.1 成员信箱（已确认）

<a id="fig08"></a>

![图 08 · Member Mailbox 与 Activation Engine](images/08.png)

**图 08｜Member Mailbox 与 Activation Engine**

**讲解重点：**成员信箱持久化待处理消息，进行去重、聚合、排序与按需唤醒；同一成员 Session 默认串行，跨成员和任务并行。

**案例：**订阅和 Leader 的 @ 同时要求测试同一工作项的 v3。信箱保留两个触发来源，同一验证轮次只派发一次。

**阅读校正：**批量窗口数值仅为示意；真人走通知或待办而非 Harness Turn；Teams 消息和 Harness 会话历史分别维护。


每个 Team Session 下每个 Agent Member 有一个逻辑信箱，不要求创建独立物理队列。公共消息原文仅由 Message Service 保存，Mailbox 保存消息/事件/任务引用、触发原因、优先级、关联任务和因果关系、处理状态。普通事件、任务分配等都汇聚至统一唤醒机制。

```mermaid
sequenceDiagram
    participant R as Router / Event Engine
    participant M as Member Mailbox
    participant A as Activation Engine
    participant G as Harness Gateway
    R->>M: 写入触发记录 A
    A->>M: 领取待处理批次
    A->>G: 使用稳定请求 ID 发起 Turn 1
    R->>M: 执行期间记录 B、C、D
    G-->>A: Turn 1 终态
    A->>M: 确认实际处理结果并领取下一批
    A->>G: 合并相关 B、C，发起 Turn 2
    Note over M,A: 独立任务 D 保留边界，不盲目拼接
```

### 6.2 批量消费（已确认方案 B）

| 消息类型 | 行为 |
|---|---|
| 普通相关消息 | 同一任务、相容权限范围内聚合成一个 Turn |
| 上下文变化 | 合并增量引用，保留最新权威状态与原始记录 |
| 独立任务、审批、不可合并事件 | 单独保留处理语义、因果与结果 |
| 紧急纠偏 | 若 Harness 支持 Steer，可介入当前 Turn；否则排队或安全停止重启 |
| 暂停/取消 | 独立控制通道，不等待普通 Mailbox 消费 |

不跨 Team Session、不同权限主体或不相容任务合并。批量消费不能丢失独立任务、审批事件或因果链，不能为了减少调用而延迟紧急控制。建议使用有限聚合窗口、批次上限、超时和优先级，数值压测确定。

当订阅和 Leader 的 @ 都指向同一验证工作，先解析为第 7.4 节的验证记录。Mailbox 保留两个来源并引用同一次执行。未指明对象或版本的自然语言请求先澄清或关联已有工作项，明确要求的独立复核单列。

### 6.3 Activation Engine

负责去重、会话串行、优先级、公平性、额度检查、批次生成、执行请求及关联、失败恢复。建议持久化 Activation 生命周期：Pending → Claimed → Submitted → Running → Terminal，另记录 Unknown / WaitingCapacity / Cancelled 等语义，具体枚举待评审。

提交 Gateway 成功仅表示受理，不表示消息已处理。区分投递进度、执行完成和业务处理确认；按实际结果确认每条待办。抢占信箱领取权建议使用事务/租约及 fencing，超时恢复时先对账已有执行；不可因 Worker 重启并发启动同一 Session 的多个 Turn。

<a id="s07"></a>
## 7. 共享任务中心与验收

### 7.1 权威动态任务图

<a id="fig09"></a>

![图 09 · Shared Task Center 与动态任务图](images/09.png)

**图 09｜Shared Task Center 与动态任务图**

**讲解重点：**Task Engine 保存动态任务图、依赖、负责人和验收条件；成员在协作模式与权限允许时创建、拆解、分配和认领任务。

**案例：**报告 Agent 负责编写，财务确认退货口径，业务负责人验收。财务从群里确认后，Pack 的同一待办同步显示结果。

**阅读校正：**图内任务图与状态串联只是示意；依赖须无环、领取须原子化；阻塞和审批不是所有任务的必经状态。


Shared Task Center 是可持久化的协作事实与调度基础，而不仅是看板。每个根 Task 可动态创建子任务、变更负责人、依赖和优先级；任务图约束由 Task Engine 强制执行。授权自治由不同协作模式决定，而非所有动作必须经过 Leader。

```mermaid
flowchart TD
    A[需求分析] --> B[架构设计]
    B --> C1[连接器权限调研 · 动态新增]
    B --> C2[CLI 安全评估 · 动态新增]
    C1 --> D[网关方案与实现]
    C2 --> D
    B --> E[接口开发]
    D --> F[集成与安全测试]
    E --> F
    F --> H[验收]
```

建议任务至少具备目标、负责人、依赖、完成条件、预期交付物、验收方式、优先级、状态、授权上下文引用、所属阶段及事件关联。任务创建与依赖修改必须验证无环及成员资格；领取使用原子状态转换，防止两个 Agent 同时成为唯一负责人；对已开始任务追加依赖、删除任务、取消、重开应定义明确规则，保留版本历史。

根任务记录业务负责人，每个工作项记录当前执行者和验收人或规则。执行交接、业务责任转移和验收人变更分别留痕。工作台把当前待处理事项、处理人及到期后的升级人一起显示。

### 7.2 Task 与 Turn 状态分离（已确认）

<a id="fig10"></a>

![图 10 · 任务状态机与可配置验收机制](images/10.png)

**图 10｜任务状态机与可配置验收机制**

**讲解重点：**正常主线：未开始 → 进行中 → 待验收 → 已完成。阻塞、待批准是可恢复分支；失败和已取消是终止分支；验收不通过返回进行中。

**案例：**开发在 v2 测试期间交付 v3。v2 报告仍归 v2，测试 Agent 针对 v3 独立验证，符合门禁后才解锁相应下游。

**阅读校正：**采用最后重绘版，但图中待批准的恢复箭头、失败节点连线仍有简化/偏差。合法转换以正文 7.2 Mermaid 为准：审批通过回到进行中；不可恢复的执行失败进入失败；授权取消可由非终态触发。N1–N5 只是可配置示例，不是固定阶段。


```mermaid
stateDiagram-v2
    [*] --> NotStarted
    NotStarted --> Running: 启动
    NotStarted --> Blocked: 前置条件未满足
    Blocked --> Running: 条件满足且获准启动
    Running --> Blocked: 等待依赖或外部事件
    Running --> PendingApproval: 需要授权
    PendingApproval --> Running: 审批通过
    PendingApproval --> Blocked: 拒绝或需调整
    Running --> PendingAcceptance: 提交成果
    PendingAcceptance --> Completed: 验收通过
    PendingAcceptance --> Running: 返工
    Running --> Failed: 无法恢复
    Running --> Cancelled: 授权取消
    NotStarted --> Cancelled: 取消
    Blocked --> Cancelled: 取消
    PendingApproval --> Cancelled: 取消
    PendingAcceptance --> Cancelled: 取消
    Completed --> [*]
    Failed --> [*]
    Cancelled --> [*]
```

此图为建议状态细化，不穷举所有恢复、取消及重开条件。未开始、进行中、阻塞、待批准、待验收、完成、失败是已确定的核心语义；取消作为控制状态，是否单独增加暂停状态待专项确认。Agent 可以请求转换，不直接改表。一个任务可多次执行 Turn，等待不占 Runtime 槽位。Turn 成功也不等于任务完成；Turn 失败可在策略内恢复，不必立即将根任务标为失败。

### 7.3 可配置验收（已确认方案 B）

| 方式 | 示例 |
|---|---|
| Agent 自主提交 + 基础规则 | 简单资料收集，满足交付物要求即完成 |
| 自动验收 | 接口测试、文件存在、结构校验、流水线结果 |
| 专家 Agent 评审 | 技术方案、报告完整性、风险分析 |
| 人工验收 | 需求确认、重大交付、关键决策 |
| 组合门禁 | 测试通过 + 安全评审 + 负责人批准 |

任务创建者可在授权范围内定义完成条件、交付物及验收方式，平台强制门禁与审批资格始终生效。验收结论绑定具体输入和产物版本。持久化结论与事件后，仅解锁满足该版本要求的下游依赖。拒绝时记录原因与返工目标。根任务按实际状态、完成条件和证据呈现进展。

### 7.4 按版本验证与返工

| 情况 | 处理规则 |
|---|---|
| 测试 v2 时开发提交 v3 | 验证记录固定输入版本、产物版本和验收条件版本。迟到的报告归入 v2。将依赖已变输入的工作项置为待复核，v3 必须取得适用证据 |
| 订阅和人工 @ 同时派发同一测试 | 以工作项、输入版本集合、验收目的及轮次唯一确定验证记录。并发创建只接受一次，两个触发来源都可追溯。获准重试或独立复核各有自己的记录 |
| 协作验收驳回 | 在当前任务内记录被拒版本、理由和负责修改的人，重做受影响工作项，再提交新版本。保留已通过且输入、验收条件均未变化的证据 |
| Pack 退回已交付版本 | 依第 17.2 节关联后续返工委托。冻结原轮次和证据，验收者可查看被退版本、影响范围与新交付之间的关系 |

<a id="s08"></a>
## 8. Event Engine 与动态事件订阅

### 8.1 结构化事件体系（已确认）

<a id="fig11"></a>

![图 11 · Event Engine 与动态事件订阅](images/11.png)

**图 11｜Event Engine 与动态事件订阅**

**讲解重点：**结构化事件持久化后按订阅范围与条件匹配，经过 Guard、Mailbox 和 Activation 触发后续动作。

**案例：**测试 Agent 订阅开发验收事件后结束 Turn，事件到达时复用 Session 唤醒。

**阅读校正：**注册订阅时检查已有事实，避免错过事件；至少一次投递配合幂等，不保证全局有序或恰好一次；外部事件接入为后续。


Event 描述已经发生的事实，Subscription 定义谁关心该事实及条件，Hook 定义某生命周期点执行的受控动作。系统事实由权威服务生成，Agent 发布自定义事件不能伪造任务完成、阶段通过或审批通过。

| 组件 | 职责 |
|---|---|
| Event Store | 持久化业务事件、历史与追踪信息；不是完整 Event Sourcing 权威源 |
| Event Bus | 可靠发布、异步投递、重试 |
| Subscription Manager | 静态/动态订阅、范围、权限、过期、取消 |
| Event Matcher | 确定性匹配类型、条件、作用域及资源状态 |
| Event Dispatcher | 分发至 Mailbox、Loop、Hook 或上层回调 |

事件分类建议：Team、Session、Message、Task、Stage、Agent Turn、Artifact、Workspace、Approval、Guard、Timer、Custom、External。Workspace 文件事件可能高频，建议只将必要变更纳入协作事件；具体协议、过滤和窗口待议。

### 8.2 订阅模式

| 模式 | 语义 |
|---|---|
| 一次性 | 首次满足后逻辑失效，消费与触发原子化或可恢复 |
| 持续 | 每个合法匹配的事件均可触发，受频控 |
| 条件 | 只在条件成立时触发，可关联任务权威状态 |
| 限时 | 指定有效期，超时生成事件或通知 |
| 组合条件 | 如需求通过、方案完成、环境就绪均满足后启动；需要定义 AND/OR、版本及重复触发规则 |

订阅可由用户预定义，也可由授权 Agent 在运行时通过 MCP 注册。等待 Agent 结束 Turn，由 Event Engine 持久化订阅。Task / Team Session 关闭、成员移除时取消或清理对应订阅；长期 Team 订阅独立管理。注册时读取当前权威状态并协调事件游标，防止事件先发生后订阅造成永久等待。

```mermaid
sequenceDiagram
    participant W as 开发 Agent
    participant E as Event Engine
    participant T as Task Engine
    participant M as Mailbox
    participant A as Activation
    W->>E: 注册方案验收通过的一次性订阅
    E->>T: 检查当前版本与状态
    E-->>W: 订阅已持久化或已满足
    Note over W: 结束 Turn，等待不占槽位
    T->>E: 方案验收通过事件
    E->>M: 幂等写入目标成员待办
    M->>A: 唤醒候选
    A-->>W: 通过 Harness 复用 Session 执行新 Turn
```

### 8.3 事件契约（建议）

建议包含 event_id、event_type、schema_version、occurred_at、source、team_id、session_id、task_id、aggregate_id/version、actor、correlation_id、causation_id、授权上下文引用和最小必要 payload。因批量消费可能有多个父事件，支持因果链接数组或关联表。事件中不放凭证或不必要的敏感正文。可靠投递、顺序、幂等与重放详见第 15 章。

<a id="s09"></a>
## 9. Hook Engine 与生命周期门禁

### 9.1 作用范围与触发方式（已确认）

<a id="fig12"></a>

![图 12 · Hook Engine 与动态 Hooks](images/12.png)

**图 12｜Hook Engine 与动态 Hooks**

**讲解重点：**Teams 的三层 Hook 为平台级、Team 级、协作流程级；支持规则、API、Agent、审批、事件五种执行类型，阻塞或非阻塞及运行时注册。

**案例：**开发 Agent 发现潜在越权后，在授权范围内增加安全评审 Hook，等待通过才推进。

**阅读校正：**图中 before_tool、after_turn、Sandbox 等是 Harness 执行级 Hook 的示意，不应混为 Teams Hook；动态注册不得削弱强制门禁。


| 层级 | 示例 |
|---|---|
| Platform Hooks | 权限、审计、资源准入、安全合规 |
| Team Hooks | 消息规范、公共产物要求、特定团队工作规范 |
| Collaboration Hooks | 阶段门、任务完成、审批及动态协作约束 |

Teams Hooks 是协作生命周期扩展，Harness Hooks 是 Agent 执行生命周期扩展，两者独立。首版支持阻塞式（Blocking）与非阻塞式（Non-blocking）、预配置及运行时动态注册。阻塞指状态机逻辑等待，不是长时间阻塞线程或保持 Agent 常驻。

| Hook 执行类型 | 示例与执行位置 |
|---|---|
| Rule Hook | 系统确定性校验任务和产物状态 |
| API Hook | 经过网关授权调用外部 API 或内部服务 |
| Agent Hook | 通过 Harness 调度已有 Agent 进行智能评审或分析 |
| Approval Hook | 持久化待批准事项，等待合法人类操作 |
| Event Hook | 发布合法自定义事件、触发后续处理 |

### 9.2 Hook 执行及恢复

```mermaid
flowchart TD
    A[申请阶段流转或提交任务] --> H[Hook Engine 匹配作用域及触发点]
    H --> B[Blocking Hooks · 按规则执行]
    B --> C{结果}
    C -->|通过| S[提交权威状态变化]
    C -->|等待 Agent 或人工| W[持久化等待状态和恢复条件]
    W -->|合法结果事件| B
    C -->|拒绝或失败| X[阻止流转并记录原因]
    S --> O[Outbox / 已完成事件]
    O --> N[Non-blocking Hooks · 异步执行]
```

建议触发点包括 Before/After Task Create、Task Assign、Task Complete、Stage Enter/Exit/Transition、Activation、Artifact Publish 等，实际目录专项确定。平台强制规则优先，不允许低层覆盖。同步 Hook 应具备通过/拒绝/等待/失败语义；异步 Hook 失败可重试或告警，不能事后静默把已完成动作当成未发生。必须阻止流转的检查应放在 Blocking Hook，而不是 After Hook。

Agent Hook 同样受 Mailbox、Guard、资源授权和 Harness 调度限制；如果目标成员正被当前动作阻塞，需避免同 Session 等待自身的死锁，可用其他已授权评审成员或独立 Session，不能绕过权限。Hook 幂等、超时、失败策略、版本与审批结果关联均需详细设计。

### 9.3 动态注册（已确认）

人和获得授权的 Agent 可在运行中增加 Hook，例如开发发现安全风险时注册一个安全评审门禁。必须定义作用范围、触发点、执行方式、有效期、授权和审计。动态注册不能删除或削弱平台/人工强制门禁，不能追溯性改变已经确认的状态。建议动态 Hook 生命周期为注册、启用、触发、等待、完成/失败、取消/过期；防止自触发、循环注册、重复外部副作用。

<a id="s10"></a>
## 10. Agent 接入与动态能力注入

### 10.1 无侵入式接入（已确认）

<a id="fig13"></a>

![图 13 · Agent 动态能力注入](images/13.png)

**图 13｜Agent 动态能力注入**

**讲解重点：**Teams 按成员权限、协作模式和任务选择协作 MCP Tools、Skills 与 Context，由既有 Harness Gateway 组装并交给 Runtime。

**案例：**同一 Agent 在普通会话中没有团队派工工具，加入 Team 后获得当前任务允许的任务及消息工具。

**阅读校正：**图中 Cimi Teams Agent Runtime 应理解为 Cimi Harness Runtime；Teams 不自建 Runtime，不复制能力中心；首版 SubAgent 继承父 Agent，不从 Hub 任意挂载。


Agent Hub 中的 Agent 无需为了进入 Team 改写原始定义。Teams 根据执行授权、成员角色、协作模式、当前阶段，生成本次调用的协作 MCP Tools、Collaboration Skills 及 Context，通过 Gateway 现有动态注入能力装载。用户已确认 Harness 支持这三种注入。选方案 B，即按成员权限/模式动态筛选，而不是为全部成员注入完全相同的能力。

| 注入内容 | 提供方 | 用途 |
|---|---|---|
| Agent 原始 Instructions / Tools / Skills | Harness | 保留专业能力，受当前执行授权约束 |
| Collaboration Tools | Teams MCP Server | 访问共享任务、发送消息、订阅事件、登记 Hook 等 |
| Collaboration Skills | Teams | 告知协作方法、职责和工具使用规范 |
| Collaboration Context | Teams Context Center | 当前目标、任务、成员、相关消息、事实、资源引用 |
| Execution Context | Teams + Harness | 可信执行身份和资源授权；服务端传递，不能由 Prompt 自填 |

### 10.2 MCP Tools 能力目录（建议原子接口，非最终签名）

| 分组 | 建议能力 | 约束 |
|---|---|---|
| Member | list_members、get_member_status | 仅当前授权协作空间 |
| Message | send_message、mention_member、query_messages | 不伪造身份、遵守可见范围与触发控制 |
| Task | create_task、claim_task、assign_task、update_task、submit_result、request_handoff | 受模式、角色、状态机与验收约束 |
| Context | query_context、get_decision、get_referenced_resource | 权限过滤，优先权威事实和版本 |
| Event / Hook | subscribe_event、unsubscribe_event、publish_custom_event、register_hook | 系统事件不可伪造；动态动作不可降级强制规则 |
| Workspace / Artifact | list_resources、request_write_scope、publish_artifact、get_artifact | 绑定资源与版本；锁须执行层强制，文件管理复用 |
| Stage / Approval | get_stage、request_transition、request_approval | 不能自授审批权或跳过门禁 |

MCP 暴露原子能力，Skills 指导组合用法，上下文提供动态事实；MCP Server 不是另一个 Agent 执行引擎。Agent 之间不直接调用 Runtime，统一经 Teams 任务/消息/事件/Activation 组织。隐藏 Tool 只能改善上下文与误操作概率，权限必须在真实调用服务端强制执行。

### 10.3 执行适配契约（建议）

```mermaid
sequenceDiagram
    participant T as Teams Activation
    participant G as Agent Runtime Gateway
    participant R as Agent Runtime
    participant M as Teams MCP Server
    T->>T: 读取快照、权限、Mailbox 批次
    T->>G: request_id / Session / 动态能力 / 可信授权引用
    G->>G: 合并 Agent 历史、Tools、Skills、Context
    G->>R: 调度 Turn 与按需 Sandbox
    R->>M: 调用协作 MCP Tool
    M->>M: 校验真实身份、状态、权限和 Guard
    M-->>R: 受控结果
    R-->>G: Turn 状态、消息、产物、资源统计
    G-->>T: 可靠执行反馈或可查询状态
    T->>T: 对账、更新 Activation、发布协作事件
```

执行请求应能携带稳定 request_id、成员 Session、任务与批次引用、上下文版本、动态工具/技能、可信授权引用、优先级和预算、Trace 关联。反馈应覆盖受理、排队、启动、终态、错误原因、产物与资源消耗。真实字段、事件流（含 publishArtifact 独立事件）、签名/鉴权、查询取消、重复请求返回等由 Gateway 专项确认。Teams 不依赖模型生成的 member_id 或 task_id 作为可信身份。

<a id="s11"></a>
## 11. 共享上下文与长历史工程

### 11.1 上下文分层

<a id="fig14"></a>

![图 14 · 共享上下文工程](images/14.png)

**图 14｜共享上下文工程**

**讲解重点：**团队共享事实与个人 Agent Session 历史独立；按消费游标获取增量事件、摘要及授权资源，交给 Gateway 动态组装。

**案例：**测试 Agent 下一次执行只补充最新代码版本、验收条件和未消费事件，不必重放全量聊天。

**阅读校正：**Context Lake 是概念示意，不要求建设新数据湖；80%/85% 是可评估阈值示例，团队压缩策略尚待设计；长期团队记忆为后续。


| 层 | 内容 | 权威管理者 |
|---|---|---|
| Agent Context | 原始指令、Tools、Skills、知识库、原有记忆 | Harness/资源服务 |
| Member Session Context | 个体会话历史、私有执行记录及单 Agent 摘要 | Harness |
| Team Context | 长期背景、成员、角色、公共规范、已授权共享记忆 | Teams |
| Task Context | 当前任务目标、依赖、状态、验收、产物引用、决策 | Teams |
| Team Session Context | 公共消息、阶段摘要、协作事件、最新事实 | Teams |
| Referenced Resources | 用户提供的飞书文档、网页、仓库、知识库与附件引用 | Teams 管引用、来源版本及授权；内容由外部系统/文件服务提供 |

共享事实不等于共享全部模型历史。各成员的私有 Session、原始工具结果、受限文件不能默认公开。Agent 加入另一任务不会自动继承历史。团队长期经验自动提取与跨任务记忆为后续增强。

### 11.2 三类获取机制（已确认）

1. 自动注入：唤醒时注入必要规则、任务、相关摘要、增量消息、决策和触发原因。
2. 事件订阅：主动声明关注的事项，满足条件时在下一次 Turn 提供事件及相关资源引用。
3. 主动查询：使用 MCP 获取最新权威状态、公共历史及共享资源，不预先注入所有内容。

建议把动态协作上下文作为可替换层，避免每次重复追加相同背景。当前 Session 的增量游标只在实际处理语义明确时推进；区分已投递、已执行与已处理。对失败、取消、重试、显式新 Session 均需定义重送规则。

### 11.3 长历史与压缩

| 场景（示例规模） | 处理策略建议 |
|---|---|
| 百轮以内 | 近期相关消息 + 结构化任务/决策 + 必要引用 |
| 千轮 | 增量分段摘要 + 近期窗口 + 按需检索 |
| 万轮 | 阶段归档、多级索引、相关性检索和结构化事实；不全量注入 |

Teams 管理公共讨论摘要、来源区间、版本、时间和授权；Gateway 管理单 Agent 会话压缩、实际模型窗口、水位和最终上下文。两套压缩独立、互不代替。建议上一版摘要 + 新消息区间生成增量摘要，保留原始消息及决策事实，纠错产生新版本。摘要不能改写任务状态，不能将个人受限数据通过总结降级为公共数据。历史消息保留周期、压缩阈值、模型、Token 预算、检索算法、缓存失效及质量评估待定；Harness 的既有水位不能直接当成 Teams 摘要水位。

### 11.4 Context Resolver（已确认方向）

用户主动提交的外部链接作为协作材料，由 Context Resolver 识别并在有明确资源授权时统一读取、解析、登记共享引用。Agent 自主搜索、查询实时数据或修改外部资源仍使用 Harness 连接器。

处理顺序：识别资源 → 规范化资源 ID → 选择已有合法授权 → 读取与验证版本 → 校验共享范围 → 登记引用/受控缓存 → 按权限供成员查询或注入。链接不等于授权，读取不等于允许共享。首次需要用户确认时生成待授权记录；不能使用其他人的身份试探。来源变化、权限撤销或共享范围变化时重新验证，缓存及派生摘要不得绕过授权。Context Resolver 与连接器的独立读取接口需专项验证。

<a id="s12"></a>
## 12. 执行身份与连接器授权

### 12.1 基本结论（已确认）

<a id="fig15"></a>

![图 15 · 多人协作执行身份模型](images/15.png)

**图 15｜多人协作执行身份模型**

**讲解重点：**分离 Initiator、Authorizer、Executor、Principal；默认 Team 为逻辑授权主体，项目和任务限定范围，个人身份用于特殊委托。

**案例：**Leader 派工后开发 Agent 通过项目服务身份提交 PR，而不是自动沿用最后一位发言人的权限。

**阅读校正：**图中 Agent 服务身份不是另一个已确认默认授权主体；个人授权须明确且最小化，不能因为发起人身份自动继承全部权限。


**以 Team 为默认逻辑授权主体，项目与 Task 限定资源范围，个人身份作为特殊授权补充。** Team 不天然拥有飞书、Git 或其他外部系统身份，实际调用映射到已经授权的应用/服务账号或个人凭证。不能默认使用最后发言者、Team 创建者或权限最高成员的身份。

| 身份 | 语义 |
|---|---|
| Initiator | 提出任务或触发协作的人/系统 |
| Authorizer | 有权批准相应业务操作或资源委托的主体 |
| Executor | 实际执行的人或 Agent Member |
| Principal | 实际访问外部资源的应用、服务账号或被委托用户 |

例如张三提出需求，李四审批，开发 Agent 执行，Git 项目服务账号提交代码。事件触发时也保留原授权链，不由事件发送者或 Leader 自行选择权限主体。

### 12.2 Execution Context（建议逻辑契约）

每个任务具有受控授权上下文，子任务、Hooks、事件触发和 SubAgent 只继承被允许的权限，不能放大。

```yaml
# 示例：服务端生成和签发；不包含真实凭证
team_id: team-dev
project_id: project-harness
task_id: task-connector-gateway
initiator: user-product
authorization_ref: project-grant-17
executor: member-dev
principal_type: team_service
allowed_resources:
  - git:repo/harness
  - feishu:doc/design-123
allowed_operations: [read, code_write, create_pr]
forbidden_operations: [production_deploy, delete_repo]
visibility: task_authorized_members
expires_at: task_end_or_revocation
```

实际权限是外部主体真实权限、平台策略、Team 授权、项目/Task 范围、成员职责、资源委托、操作及当前权限状态的交集。使用权限不等于数据公开权限。缺少授权进入待授权或阻塞，而不是自动尝试权限更大的账号。执行身份由服务端确定，不能由模型自行决定。

### 12.3 连接器两层配置、三种授权形态

| 配置层 | 职责 |
|---|---|
| Agent 原有连接器 | 保留其专业能力，但在团队模式下仍必须受 Teams 执行上下文和连接器网关约束；不能无条件继承个人凭证 |
| Team 级共享连接器 | 配置项目公共资源和授权成员，优先采用项目应用或服务身份；底层复用 Harness |

| 授权形态 | 范围 | 适用场景 |
|---|---|---|
| Personal Connector | 用户私有账号与凭证，不作为 Team 的通用权限 | 单人使用 Agent、个人邮件和日程 |
| Team Connector | Team/项目绑定的应用或服务账号，限制资源与动作 | 代码仓库、项目群、公共知识库 |
| Resource Grant | 用户对特定资源和操作的受限委托，不共享账号 | 将指定个人有权共享的飞书文档用于团队任务 |

Team 统一配置可复用连接能力，不复制真实凭证；授权服务保存凭证引用、资源 grant、有效期和审批依据。外部事件接入（飞书群、Git PR、业务系统事件）后续通过 Team Connector Adapter 认证来源、映射身份和事件，不自动获得业务操作授权。

### 12.4 两层授权与授权生命周期（已确认）

第一层：用户将账号连接到 Harness，外部系统支持时可复用有效凭证，避免每次登录。第二层：用户明确授权某 Team / Task 访问某个资源，限制操作、受众、成员、有效期。两层缺一不可。只要两层授权均有效且逐次鉴权通过，就不要求每次人工确认。

| 授权时效 | 默认/适用场景 |
|---|---|
| 单次 | 一次指定操作，成功或按规定消费后失效 |
| 当前 Task 生命周期 | 个人资源委托推荐默认，可多次读取同一资源 |
| 限时 | 用户指定有效期，例如若干天 |
| 持续 | 用户主动选择固定资源长期使用，撤销/外部权限失效时停止 |

授权期限与资源范围独立，持续授权某一文档不代表永久开放用户其他文档。授权过期、外部资源权限变化、成员退出、服务账号停用均需重新鉴权；具体缓存期限与撤销传播目标待定。用户离线时只要外部账号凭证与资源委托仍合法，异步团队可继续执行；无法刷新凭证时进入待授权状态。

### 12.5 Connector Authorization Gateway（连接器网关专项）

<a id="fig16"></a>

![图 16 · 连接器授权与安全架构](images/16.png)

**图 16｜连接器授权与安全架构**

**讲解重点：**个人 OAuth 凭证由可信连接器服务持有，Teams 仅持有资源 Grant；每次调用校验资源 ID、操作、身份、Team/Task 范围、有效期与结果可见性。

**案例：**A 撤回对材料 D1 的委托后，旧会话退出公共回复。新会话只纳入当前可见材料，在途产物发布前复核受众。

**阅读校正：**账号授权和资源授权是两层，授权范围与期限独立；禁止通过 CLI、Shell 或缓存绕过网关。图中合规标准名称只是示意，不代表已经认证。


```mermaid
flowchart TD
    A[Agent / Context Resolver 请求] --> I[可信身份与 Execution Context 解析]
    I --> G[Connector Authorization Gateway]
    G --> P[校验成员、Team/Task、资源ID、操作、有效期]
    P --> Q{是否允许?}
    Q -->|否| D[拒绝 / 待授权]
    Q -->|是| V[凭证托管服务选择合法授权]
    V --> C[受控 Connector / CLI 执行]
    C --> E[外部系统再次校验真实数据权限]
    E --> O[输出数据与共享范围校验]
    O -->|允许| R[返回授权接收者 / 共享上下文]
    O -->|不允许| B[禁止公共发布或按已授权规则脱敏]
```

网关建议建设为 Harness 公共能力。Teams 管理资源共享、执行授权上下文及协作可见性；网关管理可信身份解析、凭证托管、细粒度访问强制检查与审计。底层 OAuth Token 可能有广泛权限，内部 Resource Grant 必须在每个真实调用处强制收窄，而不能依赖 Prompt 或 Tool 描述。

安全底线：Agent、SubAgent、可执行 Shell、CLI、文件系统、环境变量、日志均不应暴露能绕开网关的完整个人凭证。资源范围应按真实规范化 ID 和可信解析器校验，而非仅匹配 URL 字符串；搜索、分页、批量、重定向、文档内嵌和关联资源都需要约束，不能把已授权文档链接作为访问其他资源的通行证。写入、删除、外发等高风险操作按独立授权或审批处理。

现有 Skills + CLI 连接器是否能够以独立可信服务调用、是否支持服务身份、是否可做资源级授权、Sandbox 网络和凭证注入方式均待验证。如现有实现不能强制隔离，应默认禁止个人连接器在共享 Agent 中直用，采用 Context Resolver 受控读取单份已授权文档；如连该读取路径都不具备，则暂不开放相关功能，而不是降低安全要求。

### 12.6 飞书链接完整案例与越权测试

1. 用户 A 发出文档 D1，要求团队分析。Teams 识别引用，但不自动获取整个 A 账号的权限。
2. 如果已配置合法项目应用且 D1 在项目授权范围，可直接受控读取；否则申请 A 对 D1 的明确资源委托（只读、当前 Task、授权成员、共享许可）。
3. 网关在服务端使用受托凭证读取 D1；Teams 只向具备可见权限的成员提供 D1 内容/引用，不将 A 的 Token 注入 Agent。
4. 多个 Agent 反复读取 D1，无需 A 重复授权，但每次重新检查有效授权及资源范围。
5. 用户 B @Agent 要求搜索 A 的其他文档 D2，网关拒绝使用 A 的 D1 委托。如果 B 自身有合法 D2 授权或项目已有授权，可使用该独立授权；不能自动回退到 A 的个人账号。
6. D1 中引用 D3 时，D3 必须独立校验；授权只读不能用于修改、删除或发送给未获授权的人。
7. A 撤销授权后，阻止新访问和新注入，失效缓存与派生索引；已合法披露到人的内容无法保证追回，需记录披露历史并按策略处理已保存副本与在途执行。

### 12.7 数据读取与发布双重权限

即使 Agent 可以读取敏感文档，也不代表所有 Team 成员都可以看见原文、摘要、推导结论或附件。首版公共消息空间中，对受众不满足数据权限的内容默认拒绝公开发布；脱敏必须符合确定的业务策略，不能只由 LLM 声称安全。共享 Context、Workspace、正式产物、Fast Path、记忆、观测日志及缓存都需要相同约束。

建议首期仅把经过明确共享授权且所有目标成员可见的个人文档放入公共上下文；其余内容不进入公共空间，必要时要求调整任务或通过个人 Agent 独立处理。不得把跨授权的私有信息混入同一个共享成员 Session，避免后续 @ 触发时由历史上下文泄漏。对于不同授权上下文的操作，应拒绝合并或建立明确隔离的执行环境，并限制派生结果出口。完整信息流控制、数据标签与 DLP 方案是安全专项设计的重点，不承诺仅靠模型摘要实现完美隔离。

执行开始后若授权收窄，Dispatch 标记相关在途执行，Context Center 停止提供受限历史和派生摘要。后续公共查询按第 3.4 节隔离或重建会话。消息、卡片、产物与 Pack 回传在实际发布时复核当前受众，无法确认来源或可见范围时先挂起并通知授权人。

<a id="s13"></a>
## 13. 共享 Workspace 与正式产物

### 13.1 混合架构（已确认方案 C）

<a id="fig17"></a>

![图 17 · 共享 Workspace 混合架构](images/17.png)

**图 17｜共享 Workspace 混合架构**

**讲解重点：**Team Workspace 用于长期资料，Task Workspace 独立共享；各 Agent Sandbox 独立并按权限挂载；正式产物经 publishArtifact 发布至文件管理/S3。

**案例：**架构 Agent 将 design.md 写入任务共享目录，开发 Agent 跨节点直接读取，验收后发布正式版本。

**阅读校正：**明确首版采用共享文件系统 + S3 混合方案，不是 S3 同步替代共享挂载；不建设实时协同编辑器，存储产品待选型。


```mermaid
flowchart TB
    TW[Team Workspace · 团队长期公共资料]
    W1[Task Workspace A · 共享工作文件]
    W2[Task Workspace B · 独立隔离]
    TW -->|授权引用| W1
    TW -->|授权引用| W2
    S1[产品 Agent · 私有 Sandbox]
    S2[开发 Agent · 私有 Sandbox]
    S3[测试 Agent · 私有 Sandbox]
    W1 <-->|受控挂载| S1
    W1 <-->|受控挂载| S2
    W1 <-->|受控挂载| S3
    W1 -->|publishArtifact| FM[统一文件管理 · 正式产物]
    W2 -->|publishArtifact| FM
    FM --> S3O[(S3 · 版本 / 归档)]
```

| 空间 | 用途 | 生命周期 |
|---|---|---|
| Team Workspace | 团队规范、公共资料、长期共享文件 | Team 生命周期与归档策略 |
| Task Workspace | 同一协作任务共享中间文件、代码与报告 | Task 生命周期，结束后可归档 |
| Private Sandbox | 各 Agent 隔离执行环境、私有文件、临时计算 | Harness Session/Sandbox 生命周期 |
| Artifact Center | 正式提交、版本、验收、业务交付 | 文件管理与产物保留策略 |

不同 Sandbox 通过跨节点共享文件系统挂载同一 Task Workspace，不共享整个容器、凭证或私有目录。共享文件随 Sandbox 回收不丢失。正式产物复用现有 publishArtifact 和 S3；文件版本、发布记录由既有文件服务契约负责，Teams 管产物引用、提交者、任务、版本和验收状态。S3 不作为实时共享文件系统使用；不要求每个成员反复手工上传下载。

### 13.2 并发修改策略（已确认）

<a id="fig18"></a>

![图 18 · 多 Agent 文件并发协作](images/18.png)

**图 18｜多 Agent 文件并发协作**

**讲解重点：**普通文件采用责任分工、写入隔离与必要的受控锁；代码使用 Git Branch/Worktree；文档分章节合并；正式产物版本不可覆盖。

**案例：**两个开发 Agent 独立分支实现功能，集成 Agent 合并并处理冲突，测试 Agent 验证集成结果。

**阅读校正：**图中在线编辑及多人同文件实时编辑为概念示意，不是首版要求；文件锁须在存储/执行层强制，不能仅靠 MCP 约定。


| 文件类型 | 策略 |
|---|---|
| 普通共享文件 | 按任务分配写入责任/目录，必要时文件锁；可并发读取 |
| 代码 | Git Branch / Worktree 或隔离 clone；各成员独立开发，指定集成任务合并并测试 |
| 共同文档 | 章节/子文件拆分，由指定成员汇总，避免同时覆盖同一文件 |
| 正式产物 | 已发布版本不可静默覆盖；修改生成新版本并按需重新验收 |

首期不建设实时多人编辑器。Git 可先通过 Skills + CLI 实现，使用受控的项目凭证及仓库写权限。跨 Sandbox 使用 Worktree 要验证 Git 元数据路径、锁和挂载兼容性；独立 clone 可作为替代，不能假定所有共享文件系统都安全支持多主机 Git 元数据并发操作。

文件锁必须在可信存储/执行环境强制执行，不能只提供一个 MCP 锁工具。若存在绕过锁直接写挂载目录的路径，使用受控写入目录、只读挂载、隔离提交服务等方式限制。建议有租约续期、fencing、版本比较与冲突显式处理，避免失效锁持有者继续写。共享文件读写权限粒度、隔离挂载、跨节点性能、版本快照、文件事件、归档与撤权机制待选型和实验验证。

### 13.3 Workspace Manager

负责创建/挂载/归档/清理 Workspace，按 Team/Task/成员绑定路径权限，分配独立工作目录，协调写入冲突、文件锁与版本，提供文件变化事件，集成正式发布。物理挂载及 Sandbox 操作由 Harness 配合完成。Workspace Manager 第一版是内部模块，不强制独立服务。

建议正式发布记录包含 artifact_id/version、来源路径或文件快照、内容摘要/hash、任务、提交者、可见范围、验收绑定和文件管理引用。发布和验收要绑定同一不可变版本，后续修改不能让已批准内容悄悄变化。源文件的访问及派生结果仍受第 12 章数据权限约束。

<a id="s14"></a>
## 14. 协作治理、资源与调度

### 14.1 Collaboration Guard（已确认独立组件）

<a id="fig19"></a>

![图 19 · Collaboration Guard 协作治理](images/19.png)

**图 19｜Collaboration Guard 协作治理**

**讲解重点：**每次唤醒和协作动作受权限、因果链、防循环、并发、Turn/Token/时长及任务数量预算约束。

**案例：**两位分析成员给出相反结论。补一次针对争议的验证，仍缺证据时向指定负责人提交选项和影响，等待裁决。

**阅读校正：**看板百分比和效率数字均为图像生成的示例，不是测量结果或承诺；实际预算与阈值由专项确定。


Guard 贯穿 Router、Loop、Hook/Event、Mailbox、Activation 和 Fast Path，而不只是执行前的一次检查。第一版用确定性规则，后续增强智能无进展识别。Policy Engine 判断行为是否被允许；Guard 约束协作规模、速率、成本和异常，二者配合。

| 治理能力 | 控制对象 |
|---|---|
| 最大唤醒深度/轮次 | 单因果链和任务产生的 Agent Turn 数，避免无限相互 @ |
| 重复触发检测 | 同一事件/动作/目标的重复唤醒，语义重复可后续增强 |
| 进展检测 | 任务、决策、产物是否产生有效变化；无进展时告警/暂停 |
| 并发/速率限制 | Team、Task、Member Session 及平台额度 |
| 预算 | 模型调用、Token、累计执行时长、任务数量、Sandbox 消耗等 |
| 异常干预 | 超限拒绝新动作、暂停相关协作、通知、人工追加预算或取消 |
| 分歧与停滞 | 记录争议点、已有证据版本、待判定问题和负责裁决的人。没有新增任务进展、可核验证据或产物变化时，进入复核流程 |

每次输入可形成 Collaboration Trace，后续派工、消息、Hook、任务状态和订阅沿因果关系关联；并行和批次消费支持多父分支。Trace 用于可观测与局部限额，但整个 Task 还应有聚合预算，避免普通消息、自动重试或新因果链不断重置全局限制。可信人工追加预算需权限和审计。拒绝、排队和暂停要有用户可理解的原因。

遇到相互矛盾的结论时，先指定一项能区分各方判断的验证工作，记录预期证据、执行者、预算与停止条件。验证仍不能裁决时，停止该争议的自动唤醒，向指定负责人列出选项、影响和证据缺口。以 Decision 保存决定与理由，按新计划恢复。判断和升级条件可由协作定义配置。

### 14.2 双层资源调度（已确认）

<a id="fig20"></a>

![图 20 · 双层资源调度架构](images/20.png)

**图 20｜双层资源调度架构**

**讲解重点：**Teams 决定谁执行、何时执行、并发与预算；Harness Gateway 决定物理槽位、Runtime 路由和 Sandbox 资源分配。

**案例：**高优先级故障任务优先获得下一批可用额度，但首版不强制抢占正在执行的任务。

**阅读校正：**Fast Path 与 Slow Path 独立配额；平台、Team、Task、Member Session 多层并发；优先级与公平调度并行，不由 Teams 直接分配 Pod CPU 或内存。


Teams 负责谁应该执行、何时、优先级、依赖、逻辑并发与预算；Harness Gateway 负责 Runtime 实例、槽位、排队及负载均衡；Sandbox 按需分配和回收。Teams 不绑定 Pod，也不直接管 CPU/内存，但可根据 Harness 反馈控制提交速率及预算。

| 层级 | 示例（仅说明逻辑，非实际容量） |
|---|---|
| 平台 | 同时执行 1000 个 Turn 的总额度 |
| Team | 单 Team 同时执行 20 个 Turn |
| Task | 单任务同时执行 5 个 Turn |
| Member Session | 同一 Session 串行，默认同时 1 个 Turn |

建议区别已提交、Harness 排队、运行、未知、完成状态，不能无限向 Gateway 倾倒请求。Teams 预留/释放自身额度与 Harness 物理槽位不是同一件事；对账后释放额度避免泄漏。Fast 与 Slow Path 设独立并发、队列与预算，底层 AI 网关也需有配额/优先级或保留容量，避免逻辑隔离但共同模型资源被耗尽。

### 14.3 优先级与公平性（已确认方向）

选择 Priority + Fair Scheduling 而非只有 FIFO。紧急任务优先获得后续空闲额度；第一版不支持抢占式调度，避免强制中断已有操作。建议同优先级内 FIFO、跨 Team 公平轮转或权重配额、等待老化防饥饿；具体算法、权重、等待上限及与 Harness 的优先级契约待定。高优先级不代表更高数据权限，也不能越过 Guard 或安全门禁。

### 14.4 成本计量

记录 Router/Fast Responder 的直接模型消耗以及 Harness Turn 的模型、工具、Sandbox 消耗。Teams 按 Team、Task、成员与 Trace 聚合，Harness 提供真实执行计量。建议额度预留与结算结合，硬限制依赖执行层配合；异步统计存在延迟时不能承诺绝对零超支，需定义上限策略、停止条件及误差容忍。最大协作轮次、预算默认值、容量目标均未定值。

<a id="s15"></a>
## 15. 分布式一致性、可靠性与执行控制

### 15.1 权威状态数据库 + 可靠事件总线（已确认方案 A）

<a id="fig21"></a>

![图 21 · 分布式一致性与故障恢复](images/21.png)

**图 21｜分布式一致性与故障恢复**

**讲解重点：**权威状态库保存当前事实，状态与 Outbox 事件同事务写入；可靠投递、消费端幂等及稳定 request_id 对账恢复。

**案例：**Teams 重启后先查询 Harness 已有 Turn；运行中则继续等待，明确未受理才重试，未知则继续对账或人工介入。

**阅读校正：**图中 Redis、MySQL/PostgreSQL、Kafka/Pulsar 等只是候选；SLA、RTO、RPO、可用率等不是已确认目标或实测。Teams 与 Harness 的权威状态分别管理，首版不全面采用 Event Sourcing。


不采用完整 Event Sourcing 作为首版强依赖。数据库保存当前权威协作状态，Event Store 保存事件历史，消息总线传播事件。建议 Transactional Outbox 确保本地状态与事件的原子提交，消费者幂等处理；不承诺跨服务分布式事务或消息全局顺序。

```mermaid
flowchart LR
    S[Teams Service] --> DB[(权威状态数据库)]
    subgraph TX[同一本地事务]
        ST[更新任务状态和版本]
        O[写入 Outbox 事件]
    end
    DB --- ST
    DB --- O
    O --> RELAY[Outbox Relay]
    RELAY --> MQ[可靠消息总线]
    MQ --> CON[Consumer / Inbox 去重]
    CON --> DB
```

必须持久化：Team/Member、Definition/快照、Team Session、任务图、公共消息与决策、Mailbox、Activation 与 Harness Session/Turn 映射、事件及消费进度、动态 Hooks/订阅、审批/授权引用、预算、Trace 和 Workspace/Artifact 元数据。Router 临时推理、缓存不作为权威事实；记录可审计路由结果而非私有推理。持久化数据自身需要备份、灾备和恢复验证。

### 15.2 可靠投递与并发协调（详细机制建议）

| 问题 | 建议实现 |
|---|---|
| 本地状态与事件双写 | Transactional Outbox，发布失败重试 |
| 至少一次投递 | 消费端 Inbox/唯一幂等键，业务变更与确认协调 |
| 同一任务事件顺序 | 聚合版本号、按 Task 或 Session 必要顺序分区，拒绝过期状态覆盖 |
| 并发任务修改/认领 | 事务、唯一约束、乐观锁/CAS；关键范围必要时租约 |
| Worker 中途故障 | 持久化领取记录、租约与 fencing，恢复前对账 |
| 事件重放 | 区分审计/投影重放与真实业务动作，禁止盲目重复外部操作 |
| 重试与毒消息 | 有界重试、退避、死信、可操作的人工恢复记录 |

事件与状态的精确原子边界、投递 SLA、幂等记录留存、消息分区、Outbox Relay 方案等待详细设计；具体数据库和消息中间件不锁定。

### 15.3 跨 Teams 与 Harness 状态恢复

```mermaid
flowchart TD
    A[Teams 恢复 / 执行反馈超时] --> B[读取未完成 Activation 与稳定 request_id]
    B --> C[查询 Harness 执行状态]
    C -->|正在执行/排队| D[恢复关联，等待反馈]
    C -->|已完成| E[补录终态，幂等处理结果]
    C -->|明确未受理| F[使用稳定请求 ID 重试]
    C -->|状态未知| G[保留未知状态，继续对账或人工介入]
    F --> H[Harness Gateway]
```

Teams 重启不直接使所有任务失败；已有 Harness 执行可能继续。不能仅因为超时就启动重复 Turn。重复请求应由 Gateway 支持稳定请求 ID 查询/去重；若现有接口不具备，应将其列为前置改造，不以无条件重试代替幂等。对于已经产生外部副作用但响应丢失的调用，需外部幂等键、业务状态确认、补偿或人工介入；无法确认时不能承诺恰好一次。

| 故障归属 | 恢复责任 |
|---|---|
| Teams 服务、事件、Mailbox、任务/阶段、Hook 等待 | Teams |
| Runtime 实例、模型/工具/Sandbox 底层执行 | Harness |
| Turn 终态失败 | Harness 返回事实；Teams 选择重试、重新分派、阻塞或失败 |
| Teams 与 Harness 状态不一致 | Teams 对账，Harness 提供可查询执行事实 |
| 外部系统副作用不确定 | 连接器网关/业务系统对账，Teams 根据授权策略介入 |

### 15.4 暂停、恢复、取消与人工介入

控制命令与普通消息分离。暂停先阻止新调度，明确显示在途执行；若 Harness 支持安全取消则发出控制请求并等待确认，否则如实显示正在停止或等待完成。取消不等于回滚已完成外部操作，可能需要业务补偿。恢复重新检查依赖、授权、额度和配置。Steer、同一 Turn 内人工检查点仍依赖底座实际支持；首版可采用新 Turn 排队或安全终止后恢复。任务待批准/待验收持久化，不长时间占用运行线程。

<a id="s16"></a>
## 16. 端到端可观测性与评估

### 16.1 观测范围（已确认）

<a id="fig22"></a>

![图 22 · 端到端可观测性](images/22.png)

**图 22｜端到端可观测性**

**讲解重点：**Pack 业务任务 ID、Teams 协作 Trace 与 Harness Session/Turn Trace 关联，支持业务进度和技术下钻两种视角。

**案例：**从一个阻塞任务定位到动态 Hook、Mailbox 积压，再下钻到具体 Harness Turn 与工具错误。

**阅读校正：**看板中的耗时、成功率和资源值均是虚构示意；观测后端可插拔，长任务以关联 ID 串联独立执行链路，不保持跨日 Span。


| 维度 | 观测数据 |
|---|---|
| Collaboration Trace | 消息/事件来源、Router 选择及理由、因果分支、唤醒、决策记录 |
| Task Observability | 动态任务图、依赖、状态版本、阶段、阻塞、验收及交付物 |
| Member Observability | 运行/等待、Mailbox 积压、唤醒次数、任务贡献 |
| Resource Observability | Fast/Slow 模型消耗、Turn 数、队列时间、Token、Sandbox 及预算 |
| Governance Observability | Guard 超限、权限拒绝、授权/撤销、Hooks、审批及人工干预 |

Cimi Pack 业务 task_id → Teams team/session/task/collaboration_trace_id → activation_id → Harness session/turn/trace_id 串联端到端。批量唤醒使用因果链接，不强制每条记录只有一个父事件。跨天任务用关联 ID 串联多个短生命周期 Trace，避免维持持续数天的开放 Span。Teams 不复制 Harness 全部工具/模型日志，而是通过关联下钻。

### 16.2 两种观测视角

业务用户：查看真实任务进度、负责人、产物、关键决策、阻塞原因与需要人工处理的待办，避免暴露复杂调度细节。技术人员：查看路由、事件、订阅、Mailbox、Activation、Guard、Hooks、对账和 Harness 执行追踪。观测数据仍遵守访问权限和脱敏；禁止记录裸 Token、受限文档内容或无必要的个人数据。

真人待办携带权威系统、事项标识、任务、问题、关联版本、当前处理人、期限、升级人及处理状态。群里点确认与 Pack 点确认提交到同一权威写入方，按同一事项和预期版本接受一次决定。并发、重试或转派后的旧卡片只显示权威结果或要求刷新。已读仅改变通知状态，逾期触发提醒或升级，业务等待仍须合法决定才能解除。

### 16.3 指标与告警（建议）

| 类别 | 建议指标 |
|---|---|
| 交互 | Fast Path P50/P95 响应时延、超时率、转 Slow 比例、路由准确性 |
| 调度 | Mailbox 等待、队列积压、唤醒成功率、重复抑制、Harness 排队时间 |
| 协作 | 完成/验收率、阻塞时长、有效协作轮次、无进展告警、返工率 |
| 资源 | Token/任务、模型调用/任务、并发使用率、预算超限率 |
| 可靠性 | Outbox 延迟、死信、重复事件、对账积压、恢复耗时 |
| 安全 | 越权拒绝、授权过期、撤权传播、敏感数据发布拦截 |

首版重点为完整留痕、关联 ID、状态、阻塞原因、资源消耗及可诊断性。原生调试页面逐步增强，团队质量评估、协作策略对比、智能诊断后续支持。开放标准化观测数据出口，可对接 Langfuse、OpenTelemetry 等现有观测基础设施，不与某个后端强耦合；具体协议和后端待选型，数值 SLO 待容量及业务验证。

<a id="s17"></a>
## 17. Cimi Pack 集成契约

### 17.1 边界与生命周期（已确认）

```mermaid
sequenceDiagram
    participant U as 用户
    participant P as Cimi Pack
    participant T as Cimi Teams
    participant H as Cimi Harness
    U->>P: 选择项目内已启用且已授权的 Team
    P->>T: 委托业务目标、资源与关联 ID
    T->>T: 创建独立 Team Session / 根 Task / 运行快照
    T-->>P: 返回协作关联与受理状态
    T->>H: 调度 Agent 执行
    H-->>T: 执行反馈和产物引用
    T-->>P: 协作状态、待办及结果事件
    T->>T: 内部验收并完成协作任务
    T-->>P: 交付物、协作结论、终态
    U->>P: 最终业务验收
    alt 业务通过
        P->>P: 记录通过及交付版本
    else 业务驳回
        P->>T: 被退版本、决定 ID、原因与影响项
        T-->>P: 返回关联的返工委托，保留原交付与未受影响证据
    end
```

Pack 拥有项目、业务 Task、业务目标和最终验收；Teams 拥有内部任务图、成员执行关联、协作过程、协作验收。Pack 不应复制一套内部任务引擎；可展示 Teams 投影及深链。审批归属按动作类型决定，Pack 自己的业务审批不能被 Teams 内部 Agent 直接标记为通过。涉及双方的等待通过授权审批事件衔接，不双写权威表。

### 17.2 内部接口与事件（建议）

| 方向 | 契约能力 |
|---|---|
| Pack → Teams | 创建/复用 Team、委托任务、查询状态/产物、提交用户消息、暂停/取消、传递合法审批结果 |
| Teams → Pack | 受理、协作状态变更、阶段进度、待人工介入、产物发布、内部验收终态、失败原因 |
| Teams → Harness | 受控执行请求、Session、动态 Tools/Skills/Context、权限与优先级引用、状态查询/控制 |
| Harness → Teams | 执行状态、工具/产物关联、资源统计、异常和终态 |

Pack 首次委托使用稳定的 `business_task_id` 和 `delegation_id`。Teams 检查项目使用授权、已启用的 Team 与协作定义版本，返回协作关联及快照。接口应支持查询补偿、错误分类和聚合版本。传输协议、UI 订阅方式与真实字段由集成专项核实。

业务人员在群或 Pack 处理同一待办时，由该类决定的权威系统写入。Teams 内部口径确认及协作验收写入 Teams，最终业务验收写入 Pack。两个入口引用同一事项并接收处理回执。

业务驳回以 Pack 的决定标识、原委托和被退交付版本定位。记录原因、受影响工作项和负责人，返回同一业务任务及 Team 下的新返工委托标识。相同决定并发或重送只创建一轮。原协作终态和历史验收保留，新轮次按当前权限引用仍适用的证据，最终业务通过由 Pack 对新交付版本独立记录。

<a id="s18"></a>
## 18. 服务划分、部署与基础设施

### 18.1 四类粗粒度部署单元（已确认方案 B）

<a id="fig23"></a>

![图 23 · 服务划分与部署架构](images/23.png)

**图 23｜服务划分与部署架构**

**讲解重点：**首版四类粗粒度单元：API Service、Collaboration Service、Dispatch Worker、Intelligence Service；无状态多实例，独立按负载扩展。

**案例：**进度查询暴增时扩 Intelligence，信箱堆积时扩 Dispatch，不需整体放大所有组件。

**阅读校正：**图中通用 teams-service 等拆分不是最终部署方案；以正文四类服务为准。数据库、消息中间件、存储、观测产品和 Pod 数量未选定，A2A 等是后续。


| 部署单元 | 主要职责 | 扩展依据 |
|---|---|---|
| Teams API Service | 业务接入、Team/成员/协作定义管理、Session、任务/资源查询、消息入口、MCP 接入端 | API QPS、并发连接、读负载 |
| Teams Collaboration Service | Loop、Task、Stage、Policy、Hook、Event、Guard、权威协作写入、Workspace/授权关系模块 | 状态变更、规则与事务负载 |
| Teams Dispatch Worker | Mailbox 消费、Activation、执行适配、异步事件处理、Outbox 转发/对账恢复 | 队列深度、待唤醒数、Gateway 反馈 |
| Teams Intelligence Service | Router、Fast Responder、共享上下文摘要及 Context Resolver | 快速交互、模型调用负载、资源解析负载 |

这是逻辑模块与物理部署的对应方向；内部模块可共享代码，必须保持明确服务接口和权威写入边界。Dispatch Worker 不能绕过 Collaboration Service 的状态规则；同库是首版基础设施选项，不意味着任意服务可直接改任意表。Workspace Manager 暂作为内部模块，跨节点存储与 Sandbox 挂载由公共能力配合。

### 18.2 部署架构示意

```mermaid
flowchart TB
    LB[API Gateway / Load Balancer]
    API[Teams API Service · 多副本]
    COL[Collaboration Service · 多副本]
    INT[Intelligence Service · 多副本]
    WORK[Dispatch Worker · 按积压扩展]
    LB --> API
    API <--> COL
    API <--> INT
    INT --> COL
    COL <--> MQ[可靠消息队列]
    MQ <--> WORK
    WORK <--> COL
    WORK <--> H[Harness Gateway]
    INT --> AG[AI 网关 / 受控连接器接口]
    COL --> DB[(关系数据库 · 权威状态)]
    API --> DB
    WORK --> DB
    INT --> CACHE[(缓存 / 受控索引)]
    COL --> FS[(共享文件系统)]
    H --> FS
    H --> FM[文件管理 / S3]
    API -.-> OBS[观测与审计出口]
    COL -.-> OBS
    WORK -.-> OBS
    INT -.-> OBS
```

各 Teams 服务无 Pod 本地权威状态，不把 Team 绑定某个实例。按读请求、协作事务、队列深度与模型交互负载分别扩展。Fast Path 需独立执行池、限流与预算；同一 Intelligence Service 内的长文档解析和摘要工作不能阻塞快速响应。根据压测考虑将重任务单独隔离。多副本具体数量、CPU/内存及伸缩指标待容量专项确定。

### 18.3 基础设施选型原则（待验证）

| 基础设施 | 要求 |
|---|---|
| 关系数据库 | 事务、唯一约束、版本控制、备份恢复、高可用 |
| 消息中间件 | 可靠投递、分区顺序、消费组、重试及死信能力 |
| 分布式缓存 | 非权威缓存、速率限制或短期协调；缓存失效不破坏事实一致性 |
| 共享文件系统 | 跨节点访问、持久化、挂载权限、并发语义、快照/备份、容量与性能 |
| S3 对象存储 | 复用正式文件服务、版本引用、归档与权限控制 |
| AI 网关 | Router/Fast Path 模型调用、配额和故障降级 |
| 可观测基础设施 | 跨服务链路、日志指标、脱敏、审计与留存 |

具体数据库、MQ、共享存储产品、网络和 K8s 部署拓扑没有拍板。先做真实底座契约核对与故障/安全/并发实验，再结合公司现有设施选型；不为每个逻辑模块都单独部署微服务。

<a id="s19"></a>
## 19. 端到端案例：飞书连接器细粒度授权改造

本案例用来验证整个架构是否形成闭环，不代表目前已经存在的真实执行记录。假设在 Cimi Pack 中创建一个研发业务任务，目标是为连接器网关增加文档级授权能力。团队成员为人类产品负责人、技术负责人，以及 Leader、产品、架构、开发、测试 Agent。采用中心化组织 + 阶段化门禁，保守响应策略；阶段为需求、设计、实现、验收，非平台硬编码。

### 19.1 从创建到交付的完整流程

<a id="fig24"></a>

![图 24 · 端到端协作全链路](images/24.png)

**图 24｜端到端协作全链路**

**讲解重点：**从 Pack 委托、Team Session、授权材料、Router、任务拆解、Harness 执行、事件唤醒、Hook 门禁到产物及双层验收形成闭环。

**案例：**Pack 委托研发团队，开发和独立测试经历一次需求变更。业务退回 v3 后只返工受影响的工作，最终验收保留两轮交付证据。

**阅读校正：**图中水位问答与 UI 为另一教学示例，并非真实运行界面或验证结果；N1–N5 可配置，跨 Team 自动编排与长期记忆非首版。


| 步骤 | 用户或 Agent 的行为 | Teams 的实际技术处理 | 权威事实与产物 |
|---|---|---|---|
| 1 | Pack 创建业务任务并复用研发 Team | 内部委托接口幂等创建独立 Team Session、根协作 Task；绑定 Team 与 Definition 版本快照 | Pack 业务任务；Teams 协作关联、运行快照 |
| 2 | 人工加入测试 Agent、配置项目公共连接器 | Team Manager 维护成员、角色和项目服务身份；在途显式变更需审核 | Member 关系、项目 Grant |
| 3 | 用户发出飞书现状文档 D1 | Router 识别材料；Context Resolver 发现 D1 需要用户授权，生成资源级委托请求 | 文档引用、待授权记录 |
| 4 | 用户允许当前任务只读 D1，并明确团队共享范围 | 网关校验并使用受托凭证读取 D1；Teams 仅登记授权内容与来源版本 | Resource Grant、共享引用；不向 Agent 暴露 Token |
| 5 | 用户要求开始设计 | Router 进入 Slow Path；Loop 按规则选择 Leader；Mailbox 创建待办 | Trace、Activation |
| 6 | Leader 拆解需求、方案、开发、测试任务 | Gateway 组装上下文并注入协作 MCP Tools、Skills；Leader 创建动态任务图 | Task Engine 保存任务、负责人、依赖、验收条件 |
| 7 | 产品 Agent 输出 requirements.md | 独立 Sandbox 在授权写入目录生成文件，正式提交指定版本 | Task Workspace、Artifact 版本 |
| 8 | 架构 Agent 开始设计 | 需求验收事件命中订阅，唤醒原 Session 或首次创建 Session | 事件、Mailbox、Turn 映射 |
| 9 | 架构 Agent 发现需补充 CLI 安全调研 | 调用 MCP 创建调研子任务，注册一次性订阅，结束当前 Turn | 动态任务图、订阅；等待不占执行槽位 |
| 10 | 调研完成 | Event Engine 持久化并匹配订阅，唤醒架构 Agent | 相关产物引用和增量上下文 |
| 11 | 技术负责人确认架构方案 | Rule Hook 检查交付物，Agent Hook 评审，Approval Hook 等待授权人工 | 通过后 Stage Engine 才允许进入开发 |
| 12 | 开发 Agent 并行开发 | 使用独立 Git Branch/Worktree，在不同 Sandbox 执行；项目授权限制仓库 | 代码变更及分支记录 |
| 13 | 开发过程中用户询问进度 | Fast Responder 查询共享任务状态直接回答，不启动 Leader Turn | 真实进度及查询记录 |
| 14 | 开发 Agent 发现潜在越权风险 | 经授权动态注册安全 Hook，新增越权回归任务；Guard 校验预算及触发链 | 动态门禁、测试任务 |
| 15 | 另一个成员要求读取文档 D2 | 连接器网关拒绝使用 D1 的个人授权，除非有独立有效授权 | 权限拒绝审计，不暴露 D2 内容 |
| 16 | Teams 服务重启 | Worker 恢复持久化 Activation，向 Harness 查询已有 request_id，不重复启动 | 可靠恢复、状态对账 |
| 17 | 开发交 v2，独立测试期间需求变更并提交 v3 | v2 的报告归入 v2。订阅和 Leader 的 @ 同时指向 v3 的同项验证时，只创建一次测试 | 两个版本各自的输入、测试记录与触发来源 |
| 18 | Leader 提交已验证的 v3 及交付清单 | 核对产物、需求和证据的准确版本，完成本轮协作验收 | 原协作终态、v3 交付清单 |
| 19 | Pack 业务负责人退回 v3，要求补充一项证据 | 记录被退版本、原因和影响项，重复决定关联同一返工委托。新一轮复用仍适用的已验证证据 | Pack 驳回记录、原交付与返工关联 |
| 20 | 开发补交，独立测试复核，业务负责人验收新版本 | Teams 验收本轮协作并回传，Pack 记录最终业务决定 | 两轮交付记录、业务验收版本与决定 |

### 19.2 关键链路示意

```mermaid
flowchart TD
    A[Pack 委托任务] --> B[创建 Team Session / 运行快照]
    B --> C[用户材料与资源授权]
    C --> D[Router · Slow Path]
    D --> E[Leader 拆解动态任务]
    E --> F[产品与架构任务]
    F --> G[动态调研与事件等待]
    G --> H[规则 / 专家 / 人工门禁]
    H --> I[并行开发与 Git 隔离]
    I --> J[动态安全评审与测试]
    J --> K{验收通过?}
    K -->|否| I
    K -->|是| L[发布正式产物 / Teams 终态]
    L --> M{Pack 业务验收}
    M -->|通过| N[记录业务通过版本]
    M -->|驳回| W[同一业务任务下新建返工委托]
    W --> I
    I -.-> Q[用户随时查询 · Fast Path]
    G -.-> O[事件驱动，不常驻等待]
    J -.-> R[Guard / 权限 / Trace 贯穿全链路]
```

案例验证的是：共享任务是真实状态，Agent 是按需执行者；用户查询不阻塞长任务，Hook 不要求常驻，材料授权不会导致账号权限泄露，执行重启不重复派工，Pack 与 Teams 不双写同一个业务状态。

<a id="s20"></a>
## 20. 实施路线图与技术专题清单

### 20.1 阶段划分（建议）

以下 P0 是首版内部业务闭环及安全可靠性底线，P1 是首版方向内的扩展体验与覆盖增强，可按场景与资源安排在同一大版本后续迭代；P2 是明确延后或长期演进能力。已确认的双路径、Hooks、动态订阅、Workspace 混合架构、团队身份及 Guard 均保留在首期设计基线，不因分批开发而被删除。

| 批次 | 重点交付 | 阶段出口 |
|---|---|---|
| Phase 0：契约与关键验证 | Pack/Harness 接口、连接器网关安全、共享存储挂载、数据库与消息能力、实际业务样例 | 明确可复用与缺口，验证安全路径和关键技术可行性 |
| Phase 1A：协作最小内核 | Team/Definition/Session、公共消息与 @、Router、Mailbox、Activation、基础 Task、MCP/Skills/Context 注入 | 一个 Team 可复用执行多个独立任务；已有 Agent 无侵入接入 |
| Phase 1B：受控自主协作 | 双路径、动态任务图、可配置验收、阶段、事件/动态订阅、动态 Hooks、Guard、Context Center、共享 Workspace | 依赖与事件驱动的多人多 Agent 任务闭环，等待不占槽位，用户可查询并干预 |
| Phase 1C：安全集成与稳定性 | Team 授权、个人资源委托、连接器网关、正式产物、Pack 完整集成、资源配额、故障恢复、端到端观测 | 权限隔离与故障恢复验证通过，真实业务试点及可追踪交付 |
| Phase 2：增强与开放 | 扩展协作策略、外部事件入口、原生调试增强、Team 发布与 Team as Agent、开放协议 | 按独立专题评审，基于首版稳定性推进 |
| Phase 3：长期演进 | 跨任务记忆、智能 Session 切换、异构/本地 Agent、协作质量评估、高级自主治理 | 按价值、治理和性能数据决定顺序 |

安全、状态一致性、Trace、基本资源限制不是最后才做的附属功能；Phase 1A 起应有基础贯穿，Phase 1C 是完整验证与集成收口。未达到安全门槛之前只在受控测试环境使用。

### 20.2 可直接分配给模块负责人的研发专题

每个专题均需要产出详细技术设计、接口或领域契约、异常处理、验收用例与依赖清单。以下优先级是规划建议，未指定人员和工期。

#### T01 — Team / Collaboration Definition / Session

| 需求 ID | 需求 | 优先级 | 验收要点 |
|---|---|---|---|
| T01-01 | Team 创建、人工成员管理、Agent Hub 引用及角色 | P0 | 同一 Agent 可加入不同 Team，无修改原定义 |
| T01-02 | 独立协作定义、自然语言规则、可选结构化阶段 | P0 | Team 与 Definition 解耦，支持版本化 |
| T01-03 | Team Session 创建及成员 Session 映射 | P0 | 默认复用、显式新建，跨任务隔离 |
| T01-04 | 运行快照、显式变更与实时撤权 | P0 | 新旧配置可区分，撤权不被快照覆盖 |
| T01-05 | 临时组队与归档体验增强 | P1 | 项目内可复用已有团队及配置版本 |
| T01-06 | 从消息新建或关联独立任务 | P0 | 选定授权材料、按受众回显卡片、一场讨论可关联多项任务 |

#### T02 — Collaboration Loop / Policy / Stage

| 需求 ID | 需求 | 优先级 | 验收要点 |
|---|---|---|---|
| T02-01 | 原生事件驱动 Collaboration Loop | P0 | 确定性判定无需模型，等待不常驻 |
| T02-02 | 中心化及授权自治策略、角色权限 | P0 | Leader 非唯一写入方，成员按模式操作 |
| T02-03 | 阶段门状态、规则与验收联动 | P0 | 关键门禁不可由普通消息绕过 |
| T02-04 | 圆桌、一线开团及组合策略完善 | P1 | 多轮讨论可收敛、可停止、可配置 |
| T02-05 | 自定义编排配置校验与可视化增强 | P1 | 自然语言及结构化配置受同一约束 |

#### T03 — Message / Router / Fast Responder

| 需求 ID | 需求 | 优先级 | 验收要点 |
|---|---|---|---|
| T03-01 | 公共消息、真实 @、消息持久化和来源 | P0 | 消息可见与唤醒解耦 |
| T03-02 | 统一 Router、确定性与轻量模型路由 | P0 | 不对全部 Agent 逐一调用模型 |
| T03-03 | 保守/激进响应及关键词规则 | P0 | 规则可配置、路由有理由、不会无条件广播 |
| T03-04 | No Action、Fast Path、Slow Path | P0 | Fast Path 无独立 Agent Turn，不受 Slow 队列阻塞 |
| T03-05 | 快速查询、摘要与自动升级执行路径 | P0 | 仅使用授权事实，不编造进度或执行成功 |

#### T04 — Mailbox / Activation / Harness Adapter

| 需求 ID | 需求 | 优先级 | 验收要点 |
|---|---|---|---|
| T04-01 | 持久化 Member Mailbox、批次和消费语义 | P0 | 相关消息合并，独立任务与审批不丢失 |
| T04-02 | Activation、同 Session 串行和按需唤醒 | P0 | 不重复启动同 Session 在途 Turn |
| T04-03 | 统一 Gateway 请求、执行反馈与状态查询 | P0 | 稳定 request_id、受理/运行/终态可区分 |
| T04-04 | MCP Tools、Skills、Context 动态注入 | P0 | 不修改 Agent 定义，按角色和模式过滤 |
| T04-05 | 独立暂停/取消通道、Steer 适配 | P0/P1 | 取消状态真实；Steer 依赖底座支持，未支持则安全降级 |

#### T05 — Shared Task Center

| 需求 ID | 需求 | 优先级 | 验收要点 |
|---|---|---|---|
| T05-01 | 动态任务图、创建、拆解、分配、领取 | P0 | 依赖无环、领取原子化、授权自治 |
| T05-02 | 任务状态机、阻塞、失败和控制 | P0 | Turn 终态不直接替代任务状态 |
| T05-03 | 完成条件、交付物、验收策略 | P0 | 支持自动、Agent、人工验收与组合 |
| T05-04 | 依赖驱动调度、按版本验证和返工 | P0 | 同项同版验证合并来源，过期报告只归旧版，返工仅传播至受影响项 |
| T05-05 | 进度聚合、任务视图及交接体验 | P1 | 展示真实状态，依赖及责任可追溯 |

#### T06 — Event Engine / Hook Engine

| 需求 ID | 需求 | 优先级 | 验收要点 |
|---|---|---|---|
| T06-01 | Event Store、可靠总线与事件规范 | P0 | 系统事实可信，持久化和幂等 |
| T06-02 | 静态/动态订阅、一次性/持续/条件/限时 | P0 | 结束 Turn 后自动恢复；无丢失唤醒竞态 |
| T06-03 | 组合条件、Timer 事件与订阅清理 | P0 | 任务取消或成员移除后不再错误唤醒 |
| T06-04 | Platform/Team/Collaboration Hooks | P0 | 三层约束及 Blocking/Non-blocking |
| T06-05 | 五类 Hook 执行器、运行时注册 | P0 | Rule/API/Agent/Approval/Event；不能降级强制门禁 |
| T06-06 | Hook 等待、超时、重试、恢复及防死锁 | P0 | 服务重启后仍可正确续跑 |

#### T07 — Context Center / Resolver

| 需求 ID | 需求 | 优先级 | 验收要点 |
|---|---|---|---|
| T07-01 | 共享事实、决策、消息及产物引用 | P0 | 与模型摘要分离，读取最新权威数据 |
| T07-02 | 自动注入、事件上下文、主动查询 | P0 | 上下文按任务和授权过滤 |
| T07-03 | 增量摘要、消费游标、相关检索 | P0 | 多轮历史不全量注入，不丢关键事实 |
| T07-04 | 外部资源解析和受控缓存 | P0 | 指定资源授权、版本和可见范围有效 |
| T07-05 | 万轮历史优化、质量评估及分层检索 | P1 | 在目标规模验证上下文质量与成本 |

#### T08 — 执行身份 / 连接器网关

| 需求 ID | 需求 | 优先级 | 验收要点 |
|---|---|---|---|
| T08-01 | Team 默认逻辑主体、Execution Context | P0 | 发起者/授权者/执行者/权限主体独立记录 |
| T08-02 | 项目服务身份、成员及资源操作授权 | P0 | 不因角色或 Agent 原有能力自动扩大权限 |
| T08-03 | 个人账号与 Resource Grant 双层授权 | P0 | 单次/任务/限时/持续委托；不共享原始凭证 |
| T08-04 | 连接器网关细粒度强制鉴权 | P0（Harness 依赖） | 禁止 CLI/Shell/工具绕过；资源级读取/写入测试 |
| T08-05 | 共享结果、派生数据、历史和缓存权限 | P0 | 未授权成员无法通过 @、摘要、文件或 Fast Path 获得敏感数据 |
| T08-06 | 审批、撤权、凭证失效与输出复核 | P0 | 旧成员会话隔离，在途结果发布时检查当前受众 |
| T08-07 | 外部系统事件适配、飞书双向通信 | P1 | 来源认证、身份映射与授权隔离 |

#### T09 — Workspace / Artifact

| 需求 ID | 需求 | 优先级 | 验收要点 |
|---|---|---|---|
| T09-01 | Team/Task Workspace 生命周期和隔离 | P0 | 多任务互不读取未授权文件 |
| T09-02 | 独立 Sandbox 跨节点共享挂载 | P0（Harness 依赖） | Sandbox 回收重建后共享文件仍在 |
| T09-03 | 写入范围、基础文件锁与冲突处理 | P0 | 不能通过直接文件写入绕过限制 |
| T09-04 | Git Branch/Worktree 协作、集成与测试 | P0 | 多 Agent 并行开发无静默覆盖 |
| T09-05 | publishArtifact 与正式版本/验收关联 | P0 | 验收版本不可被后续修改静默替换 |
| T09-06 | 快照、文件事件、归档、恢复增强 | P1 | 按策略保留版本及恢复工作空间 |

#### T10 — Guard / Resource Scheduling

| 需求 ID | 需求 | 优先级 | 验收要点 |
|---|---|---|---|
| T10-01 | 因果链、唤醒深度、协作轮次及重复检测 | P0 | Agent 相互 @ 不会无限执行 |
| T10-02 | 平台/Team/Task/Member Session 多层并发 | P0 | 并行受控且同 Session 不并发 |
| T10-03 | 优先级、公平调度及 Fast/Slow 资源隔离 | P0 | 高优先级优先空闲资源，低优先级不长期饥饿 |
| T10-04 | Token、模型、时长、任务、Sandbox 预算 | P0 | 超限暂停或拒绝，额度可追溯 |
| T10-05 | 进展检测与分歧裁决 | P0 | 定向验证仍无结论时，停止争议的自动唤醒并向指定负责人交付选项和证据 |
| T10-06 | 智能异常与协作质量治理 | P2 | 通过观测数据验证有效性 |

#### T11 — Distributed Reliability / Control

| 需求 ID | 需求 | 优先级 | 验收要点 |
|---|---|---|---|
| T11-01 | 权威状态库、Outbox/Inbox 可靠事件 | P0 | 状态提交与事件可靠发布 |
| T11-02 | 幂等、并发版本、局部有序及租约 | P0 | 重复/乱序投递不重复派工 |
| T11-03 | Teams/Harness 对账及未知执行恢复 | P0 | 宕机恢复不盲目重复执行 |
| T11-04 | 暂停、取消、恢复、死信与人工重试 | P0 | 在途操作真实可见，不错误承诺回滚 |
| T11-05 | 备份恢复、故障注入、横向扩展验证 | P0 | 不依赖特定 Pod，故障后可追溯恢复 |

#### T12 — Pack 集成 / Observability / Deployment

| 需求 ID | 需求 | 优先级 | 验收要点 |
|---|---|---|---|
| T12-01 | Pack 委托、事件反馈与业务验收边界 | P0 | 权威状态不双写，重复委托幂等 |
| T12-02 | 多入口真人待办、业务退回与验收 | P0 | 同一事项只处理一次，业务驳回和新交付按版本关联 |
| T12-03 | 统一跨系统 Trace、指标、审计与下钻 | P0 | 从业务 Task 定位 Harness Turn 与因果链 |
| T12-04 | 四类部署单元及基础设施验证 | P0 | 独立扩展、无状态、Fast Path 可用 |
| T12-05 | 原生调试页面及效率分析 | P1 | 技术视角可定位问题，数据可导出 |
| T12-06 | 团队调试评估、策略回放及智能诊断 | P2 | 建立质量基线与可复现评估 |
| T12-07 | Team 发布/分享/Team as Agent、A2A、异构 Agent | P2 | 独立产品与安全契约评审后建设 |

### 20.3 关键依赖与并行工作流

```mermaid
flowchart LR
    A[Phase 0 · 契约与验证] --> B[T01 领域与配置]
    A --> C[T11 一致性基础]
    A --> D[T08 权限与连接器]
    A --> E[T09 Workspace PoC]
    B --> F[T02 协作循环]
    B --> G[T03 路由 / T04 唤醒]
    C --> G
    C --> H[T05 任务 / T06 事件 Hooks]
    F --> H
    G --> H
    D --> I[T07 共享上下文]
    G --> I
    H --> J[T10 治理和调度]
    G --> J
    E --> K[T12 Pack 端到端集成]
    D --> K
    I --> K
    H --> K
    J --> K
```

T11 持久化与幂等底座、T08 权限网关、T09 共享挂载验证需要尽早启动，不能等到上层 UI 全部完成才发现关键依赖不支持。T12 的 Trace 关联从首个执行链路开始贯穿，不应最后补埋点。图中是主依赖，不表示必须完成整个专题后才能开始下游设计。

### 20.4 尚待确定的详细设计清单

| 专项 | 已确定 | 需要负责人补齐的设计输出 |
|---|---|---|
| Pack / Harness 契约 | 三层边界、委托及执行适配 | 真实接口核对、事件目录、幂等键、控制能力、SSE/回调/UI 方案 |
| 领域与配置 | Team/Definition 解耦、运行快照 | 数据模型、版本冲突、成员变更、任务/会话生命周期、归档 |
| 路由及 Fast Path | 统一 Router、Teams 自身快速响应 | 模型、确定性规则优先级、置信度、降级、延迟目标、权限与预算 |
| Mailbox | 逻辑信箱及批量消费 | 合并窗口/上限、处理语义、分区、领取租约、去重、回压 |
| 任务与门禁 | 动态图、授权自治、验收 | 状态转移矩阵、依赖变更、并发领取、失败传播、验收版本 |
| Event / Hook | 动态注册与可靠事件方向 | 事件协议、订阅竞态、组合条件、Hook 顺序、超时和恢复 |
| 上下文工程 | 自动注入/订阅/查询、公共与个人压缩分离 | 摘要模型、水位、覆盖区间、游标、检索、权限、长历史基线 |
| Connector Gateway | Team 默认主体、资源级个人授权 | 现有 CLI/凭证改造、访问代理、资源 ID 校验、撤权、数据出口、威胁模型 |
| Workspace | 挂载 + S3、独立 Sandbox、按类型控制冲突 | 文件系统 PoC、跨节点性能、锁强制、Git 兼容、快照归档 |
| 可靠性与部署 | 状态库 + 可靠事件、四类服务 | 数据库/MQ 选型、事务边界、恢复协议、租约/锁、容量/灾备 |
| 调度与可观测 | 双层调度、公平/优先级、跨系统 Trace | 额度模型、队列算法、资源计量、观测协议和指标/SLO 数值 |
| 迁移和验证 | Matrix 并行、内部试点优先 | 试点业务、老系统兼容、迁移/回退条件、生产验收标准 |

以上仍待确定的内容是实现设计与验证，而不是重新讨论是否要建设相应架构能力。

<a id="s21"></a>
## 21. 验收、测试与风险

### 21.1 建议首版验收用例

| 编号 | 验收场景 | 预期结果 |
|---|---|---|
| V01 | 创建含多个已有 Agent 的 Team，不输入任务 | 不创建常驻 Agent 执行进程或无意义 Turn |
| V02 | 同一成员三次相关请求 | 默认复用 Harness Session，三个独立 Turn，Sandbox 按既有策略复用 |
| V03 | 同 Team 同时执行两个业务任务 | Team Session、私有历史、Workspace 与权限隔离 |
| V04 | 更新 Team 定义并有在途任务 | 新会话使用新版本，在途保持快照；实时撤权仍生效 |
| V05 | 保守模式人类讨论无规则命中 | 保存公共消息，不唤醒 Agent |
| V06 | 激进模式普通相关问题 | Router 选择相关成员，不向所有 Agent 发起判断 |
| V07 | 长任务执行期间查询进度 | Fast Path 独立响应，返回真实状态且不创建 Leader Turn |
| V08 | 十条相关消息到达忙碌成员 | 合并合规批次，不丢独立事件，同 Session 串行 |
| V09 | 动态创建子任务及并发领取 | 依赖图无环，唯一负责人，非法转换被拒绝 |
| V10 | Agent 声称完成但验收未通过 | 任务未完成，不触发依赖下游 |
| V11 | Agent 订阅事件并结束 Turn | 事件到达自动唤醒，等待期间不占槽位 |
| V12 | 事件先于订阅注册发生 | 通过当前状态与游标协调正确触发，不永久等待 |
| V13 | 动态安全 Hook 注册 | 规则生效，不能删除人工强制门禁 |
| V14 | 审批等待期间服务重启 | 等待事实持久化，合法批准后恢复一次 |
| V15 | 同一事件重复投递或乱序 | 不重复派工，旧状态不能覆盖新状态 |
| V16 | Teams 故障时 Harness 正在执行 | 恢复后先对账，原 Turn 继续或终态被幂等补录 |
| V17 | Gateway 已受理但响应丢失 | 使用稳定请求 ID 查询，未确认不盲目重试 |
| V18 | A 授权 D1，B @Agent 读取 D2 | 拒绝使用 A 身份访问 D2，无凭证/内容泄露 |
| V19 | A 按任务授权 D1，多 Agent 多次读取 | 逐次鉴权，通过范围内无需反复人工批准 |
| V20 | 授权撤销、成员退出或访问范围变化 | 新调用、新注入、缓存读取被拒绝或按新权限处理 |
| V21 | Agent 通过 CLI/Shell/直连外部系统试图绕过网关 | 无可绕过的个人凭证路径，安全策略拒绝并审计 |
| V22 | 受限数据尝试通过摘要、Workspace、Fast Path、历史发布 | 未授权受众无法获得内容；未实现安全隔离时功能禁用 |
| V23 | 跨节点 Sandbox 访问同 Task Workspace | 授权文件可共享，跨 Task 文件不可见，Sandbox 回收不丢共享文件 |
| V24 | 多 Agent 同时写共享文件及代码 | 强制写入范围/锁或隔离分支；冲突显式处理 |
| V25 | 发布后修改原文件 | 已验收版本不被改变，新的版本独立提交 |
| V26 | Agent 反复相互 @ 或动态递归拆任务 | Guard 命中限制、暂停或通知，预算不被自动重置 |
| V27 | 多 Team 争用执行资源 | 公平与优先级规则生效，低优先级不长期饥饿 |
| V28 | 大量 Slow Path 负载下 Fast Path 查询 | 独立资源隔离，达到后续确定的交互 SLO |
| V29 | 千轮/万轮共享消息后唤醒成员 | 摘要、相关事实和按需查询可用，无全量注入，质量达到专项标准 |
| V30 | 从 Pack 查询业务任务执行全过程 | Trace 关联到 Team Session、事件、Activation、Harness Turn |
| V31 | Pack 重复委托同一业务任务 | 仅形成合法的唯一协作关联，不出现重复执行 |
| V32 | Teams 内部验收成功、Pack 尚未验收 | 各自状态独立，Pack 不被直接标记业务完成 |
| V33 | 扩容、滚动更新或杀掉任意 Teams Pod | 权威数据不丢，恢复路径不依赖原 Pod |
| V34 | 用户暂停或取消在途业务操作 | 新调度停止；在途状态真实，未承诺撤销已发生的副作用 |
| V35 | 一场无任务讨论交办两项工作并关联一个已有任务 | 各任务独立授权，原消息按受众显示任务卡，选定材料可追溯 |
| V36 | 同一真人待办在群与 Pack 同时确认，或转派后点击旧卡 | 权威方只接受一次合法决定，所有入口显示最新处理人及结果 |
| V37 | v2 测试中切换到 v3，订阅和 @ 同时要求同一验证 | v2 回执只归 v2，v3 的同项验证只执行一次，独立复核可另行发起 |
| V38 | Pack 拒收已交付的 v3 并重送驳回事件 | 同一决定只关联一轮返工，原协作终态保留，只重验受影响项 |
| V39 | 成员会话用过个人文档，撤权后继续提问并收到在途结果 | 公共回复只使用当前许可事实，输出复核按当前受众生效 |
| V40 | 专家结论相反，补充验证仍未消除分歧 | 停止自动唤醒，指定负责人收到争议、影响及证据，裁决后可恢复 |

以上均为验收目标，并非已有测试结果。

### 21.2 测试策略

- 单元/领域测试：任务状态机、阶段门、规则、权限、订阅匹配、配额、事件去重与版本冲突。
- 契约测试：Pack ↔ Teams、Teams ↔ Harness、MCP 与连接器网关、文件管理、身份/权限资源服务。
- 集成测试：基于真实 Agent、真实 Sandbox 与受控测试文档跑一条完整研发流程。
- 安全测试：代理越权、恶意文档 Prompt Injection、工具参数伪造、凭证旁路、跨 Task/Session 数据、派生摘要泄漏、撤权和日志泄漏。
- 故障注入：重复、乱序、断连、宕机、响应丢失、消费超时、租约失效、外部业务副作用不确定。
- 容量及稳定性：多 Team、多 Task、长历史、Mailbox 积压、Fast/Slow 混合负载、共享文件 I/O、预算与公平性；根据实际日活、峰值和任务耗时建立数值 SLO，不将示例配额当压测结论。

首次试点对研发交付注入一次需求变更及一次业务驳回，以常规汇总作对照。单 Agent、现有 Matrix 路线与新 Teams 使用同一材料、权限和验收标准，记录首轮业务验收通过率、人工协调时间、端到端交付耗时及包含失败和返工的每个合格交付成本。预设驳回样例单列，具体分母与未完成任务处理见[产品蓝图 §8.3](../product/blueprint.md#pilot-comparison)。本节用例和指标均待实际运行验证。

### 21.3 关键风险及前置门槛

| 风险 | 防范措施 / 门槛 |
|---|---|
| 个人连接器完整 Token 泄露或 Agent 成为越权代理 | 网关细粒度强制控制；无旁路凭证；未满足安全门槛禁止共享个人连接器 |
| 数据读取合法但公开发布越权 | 单独校验受众、摘要、历史、文件、日志；首版不把非公共敏感数据混入公共 Session |
| Gateway 不支持幂等请求/状态查询 | 补齐真实契约；未知状态不盲目重复执行 |
| 共享存储权限或锁无法强制 | 先 PoC 验证，使用隔离写入和受控提交替代不安全直写；不以 Prompt 锁充当安全保障 |
| 多 Agent 无意义循环、资源失控 | Guard 硬限制、因果链、任务级预算、独立 Fast Path 额度与人工介入 |
| 动态 Hooks 或事件订阅死锁、自触发 | 明确等待语义、超时、因果检查、同 Session 自等待防护 |
| Pack 与 Teams 双写状态 | 权威边界、版本化事件、幂等投影和对账 |
| 过度微服务化与交付复杂度 | 四类粗粒度服务、模块化内核、关键路径优先 |
| 旧 Matrix 与新 Teams 双线维护成本 | 明确试点、兼容边界和回退条件，成熟后单独评审迁移 |

<a id="s22"></a>
## 22. ADR 架构决策记录

下表记录已确认的架构方向。落地细节及 P0/P1 实施顺序不因 ADR 确认而自动成为最终排期。

| ADR | 决策 | 关键取舍 |
|---|---|---|
| ADR-01 | 新 Teams 原生自建，与 Matrix AgentTeams 并行 | 不将 Matrix 作为强依赖，迁移延后 |
| ADR-02 | Teams 是 Business Harness 协作控制面 | 不重写 Cimi Harness |
| ADR-03 | Pack 管业务任务，Teams 管协作任务，Harness 管执行 | 权威状态唯一，委托 + 事件衔接 |
| ADR-04 | 一个 Pack 业务任务关联一个 Team，默认独立 Team Session | Team 可复用，不首版跨 Team 编排 |
| ADR-05 | Team 与 Collaboration Definition 解耦 | 谁做与怎么做独立配置/版本化 |
| ADR-06 | 首版直接选择具体 Member，不额外抽象角色映射 | 保留成员职责，跨 Team 复用显式重映射 |
| ADR-07 | 运行时快照 + 显式动态变更 | 权限撤销实时校验，不受快照豁免 |
| ADR-08 | 统一协作内核，确定性与 Agent 自主双驱动 | N1–N5 仅业务例子，不依赖传统工作流引擎 |
| ADR-09 | Collaboration Loop 事件驱动，非持续进程 | 无需 Leader 常驻或每次事件必经 Leader |
| ADR-10 | 成员 Session 默认复用、按需新建、同 Session 串行 | 智能切换后续，跨任务隔离 |
| ADR-11 | 首版公共消息，保守/激进响应可配置 | 不首版支持私聊，公开不等于公开敏感数据 |
| ADR-12 | 动态注入 MCP Tools + Skills + Context，按权限过滤（B） | 复用 Harness，服务端强制鉴权 |
| ADR-13 | 独立 Collaboration Router 统一判断（B） | 不逐一唤醒全部 Agent，明确事件可绕过智能路由 |
| ADR-14 | No Action / Fast Path / Slow Path | Teams 自身 Fast Responder，不额外创建 Agent Session |
| ADR-15 | Member Mailbox + 批量消费（B） | 逻辑信箱，无需每个成员物理队列；独立任务语义保留 |
| ADR-16 | 独立 Collaboration Guard | 防循环、并发、资源预算、人工介入；确定性规则优先 |
| ADR-17 | 三层 Hook Engine，阻塞与非阻塞 | 平台/Team/流程；五类动作、静态与运行时动态注册 |
| ADR-18 | Event Engine 与动态订阅 | 一次性/持续/条件/限时，结构化匹配直接入 Mailbox |
| ADR-19 | 动态任务图，按协作模式授权自治（B） | 不强制所有任务操作经过 Leader |
| ADR-20 | 任务状态与 Turn 状态分离，可配置验收（B） | Agent/规则/人工/组合验收，复用 Hook Engine |
| ADR-21 | Teams 共享上下文与 Harness 单 Agent 上下文分层 | 自动注入、订阅、主动查询；具体摘要策略待定 |
| ADR-22 | Agent 原有连接器 + Team 级共享连接器 | 复用 Harness，不无条件继承个人凭证 |
| ADR-23 | Team 默认逻辑授权主体，项目/任务限范围，个人为补充 | 发起、授权、执行、权限主体独立；服务身份映射 |
| ADR-24 | 个人资源级委托、有效期内复用、逐次鉴权 | 完整凭证不共享；其他成员不能借 Agent 读取未授权文档 |
| ADR-25 | Connector Authorization Gateway 细粒度强制控制 | 连接器网关专项设计，缺少安全实现则限制功能 |
| ADR-26 | Context Resolver 管用户主动提供的授权外部材料 | Agent 自主外部查询继续经连接器，引用不等于公开权限 |
| ADR-27 | Workspace 混合模式（C） | 独立 Sandbox + 共享文件系统 + S3 正式产物 |
| ADR-28 | 按文件类型控制并发，Workspace Manager | 文件锁/写入隔离、Git Branch/Worktree、正式版本 |
| ADR-29 | 状态库 + 可靠事件（A） | Outbox、幂等、对账；不首版全面 Event Sourcing |
| ADR-30 | Teams 逻辑调度、Harness 物理调度 | 多层并发，优先级 + 公平，无首版强制抢占 |
| ADR-31 | Fast/Slow 独立资源预算 | 避免后台任务阻塞正常交互 |
| ADR-32 | Pack→Teams→Harness 端到端可观测 | 业务与技术视角，开放数据出口，不强绑定观测后端 |
| ADR-33 | 四类粗粒度部署单元（B） | API、Collaboration、Dispatch Worker、Intelligence；按负载扩展 |
| ADR-34 | 首期内部 Cimi Pack 使用，独立发布及 Team as Agent 后置 | 首版人工管理成员、不动态创建 Agent；高级评估后续 |

<a id="s23"></a>
## 23. 术语表与交付要求

| 术语 | 含义 |
|---|---|
| Business Harness | 组织人和 Agent 完成业务协作的控制面 |
| Agent Harness | Agent 的运行、工具、上下文、会话与资源执行底座 |
| Team | 可复用逻辑成员组织与公共资源授权主体 |
| Team Session | 一次独立的团队协作空间，可关联任务 |
| Collaboration Definition | 可版本化的协作规则、可选阶段、Hooks 和策略 |
| Collaboration Loop | 事件驱动的团队级决策与执行推进循环 |
| Agent Loop / Turn | Harness 中一次实际 Agent 执行过程 |
| Fast Responder | Teams 内部快速响应组件，不启动独立 Agent Turn |
| Member Mailbox | 成员待处理协作动作的逻辑信箱 |
| Activation | 通过规则与调度后发起的一次执行请求 |
| Resource Grant | 限资源、操作、受众、成员、时效的委托授权 |
| Workspace / Artifact | 工作中的共享空间 / 已发布且可验收的正式产物 |
| Outbox / Inbox | 本地事务记录待发布事件 / 消费端去重与处理记录 |
| Trace / Causation | 跨系统链路关联 / 事件和动作之间的实际因果关系 |

### 各模块详细技术方案统一交付模板（建议）

1. 目标、范围、非目标及相关 ADR。
2. 现有能力核对、复用方案、依赖及需要改造的公共能力。
3. 模块职责、领域模型、状态机、核心时序和权限边界。
4. 接口/事件契约、存储方案、事务一致性、并发与错误处理。
5. 安全设计、数据生命周期、故障恢复、资源与观测。
6. 选型对比和 PoC 结果，明确未验证假设。
7. 需求拆解、优先级、里程碑、验收测试与回退计划。

## 结语

Cimi Teams 的总体架构决策已基本收敛。核心不是简单把多个 Agent 放到群聊中，而是建立一套可复用、事件驱动、有权威状态、受权限与预算约束的协作内核：以 Team 定义成员组织，以 Collaboration Definition 定义协作规则，以任务中心管理协作事实，以 Router、Mailbox、Event、Hooks 和 Guard 组织执行，以共享上下文与 Workspace 承接协作成果，并复用 Cimi Harness 执行 Agent Turn。

下一阶段建议直接启动详细技术设计及关键依赖验证，以 Cimi Pack 的真实业务任务为首个闭环，重点先验证连接器网关、共享存储挂载、Gateway 执行契约和可靠事件基础，再推进内核开发与受控试点。数据库、消息队列、文件系统具体产品、模型、字段、接口协议、SLO、人员与工期均尚未拍板；应由实际技术评审及验证决定，不在总体架构阶段虚构定值。


## 附录：24 张配图索引

| 编号 | 专题 | 对应章节 |
|---|---|---|
| 01 | [产品定位](#fig01) | 1.1 |
| 02 | [总体技术架构全景](#fig02) | 2.2 |
| 03 | [三大平台职责与系统边界](#fig03) | 2.1 |
| 04 | [核心领域模型](#fig04) | 3.1 |
| 05 | [多种协作模式](#fig05) | 4.1 |
| 06 | [Collaboration Loop 核心协作引擎](#fig06) | 4.2 |
| 07 | [Collaboration Router 与双路径架构](#fig07) | 5.3 |
| 08 | [Member Mailbox 与 Activation Engine](#fig08) | 6.1 |
| 09 | [Shared Task Center 与动态任务图](#fig09) | 7.1 |
| 10 | [任务状态机与可配置验收机制](#fig10) | 7.2 |
| 11 | [Event Engine 与动态事件订阅](#fig11) | 8.1 |
| 12 | [Hook Engine 与动态 Hooks](#fig12) | 9.1 |
| 13 | [Agent 动态能力注入](#fig13) | 10.1 |
| 14 | [共享上下文工程](#fig14) | 11.1 |
| 15 | [多人协作执行身份模型](#fig15) | 12.1 |
| 16 | [连接器授权与安全架构](#fig16) | 12.5 |
| 17 | [共享 Workspace 混合架构](#fig17) | 13.1 |
| 18 | [多 Agent 文件并发协作](#fig18) | 13.2 |
| 19 | [Collaboration Guard 协作治理](#fig19) | 14.1 |
| 20 | [双层资源调度架构](#fig20) | 14.2 |
| 21 | [分布式一致性与故障恢复](#fig21) | 15.1 |
| 22 | [端到端可观测性](#fig22) | 16.1 |
| 23 | [服务划分与部署架构](#fig23) | 18.1 |
| 24 | [端到端协作全链路](#fig24) | 19.1 |

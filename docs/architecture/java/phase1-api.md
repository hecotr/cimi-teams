# Cimi Teams 一期对外接口文档

> **文档定位**：一期 Java 侧对外暴露的全部接口，供前端（Vue）、Dispatch Worker、Agent（经 MCP）开发与评审。评审通过后再生成 OpenAPI 与 proto 文件。\
> 日期：2026-12-07\
> 状态：**草案待评审**\
> 范围：前端 REST、WebSocket 帧协议、Worker gRPC、Agent MCP Tools。Cimi Pack 的 Open API 在二期，不在本文。\
> 相关文档：[一期数据库表结构](phase1-db-schema.md) · [Java 后端技术架构](backend-java-imple.md) · [Agent 接入：opencode + ACP](agent-access-opencode-acp.md) · [功能清单](backend-java-features.md)

---

## 目录

0. [通用约定](#a00)
1. [通用数据对象](#a01)
2. [认证与用户](#a02)
3. [项目](#a03)
4. [团队与成员](#a04)
5. [Agent 定义与提供方（管理）](#a05)
6. [会话（IM）](#a06)
7. [消息（IM）](#a07)
8. [任务](#a08)
9. [待办、审批与验收](#a09)
10. [文件、Workspace 与产物](#a10)
11. [Agent 执行与控制](#a11)
12. [工作台与看板](#a12)
13. [通知](#a13)
14. [搜索](#a14)
15. [管理后台](#a15)
16. [运维观测](#a16)
17. [WebSocket 帧协议](#a17)
18. [Worker gRPC 接口](#a18)
19. [Agent MCP Tools](#a19)
20. [错误码](#a20)

---

<a id="a00"></a>
## 0. 通用约定

### 0.1 基础

| 项 | 约定 |
|---|---|
| 基础路径 | `/api/v1` |
| 协议 | HTTPS，JSON（`Content-Type: application/json; charset=utf-8`） |
| 认证 | `Authorization: Bearer <accessToken>`。除 `/auth/*` 外的接口都需要 |
| 字段命名 | 小驼峰 |
| ID | 32 位无横线 UUID 字符串，如 `3f2b9c0e8d7a4e1f9b6c5a4d3e2f1a0b` |
| 时间 | ISO 8601 字符串，**带北京时间偏移**，如 `2027-01-10T16:00:00.000+08:00`。请求中的时间也必须带偏移量；数据库按北京时间存储 |
| 枚举 | 英文大写字符串，取值与 [表结构文档](phase1-db-schema.md) 一致 |
| 动作类接口 | 用 `POST /资源/{id}:动作` 表示，如 `POST /tasks/{id}:claim` |

### 0.2 统一响应

成功：

```json
{ "code": "OK", "message": "success", "data": { }, "traceId": "4bf92f35…" }
```

失败：

```json
{ "code": "TASK_4091", "message": "任务已被其他成员认领", "data": null, "traceId": "…",
  "details": { "currentVersion": 5 } }
```

HTTP 状态码表示错误类别（400 参数错误、401 未登录、403 无权限、404 不存在、409 冲突、422 业务规则不允许、429 限流、500 服务错误），`code` 表示具体原因，见第 20 章。

### 0.3 分页

**游标分页**（列表默认）：请求 `?cursor=<上一页返回的 nextCursor>&limit=20`（limit 最大 100）；响应：

```json
{ "items": [ … ], "nextCursor": "eyJ…", "hasMore": true }
```

**页码分页**（仅管理后台）：请求 `?page=1&size=20`；响应 `{ "items": [ … ], "total": 123, "page": 1, "size": 20 }`。

### 0.4 并发与幂等

| 机制 | 用法 |
|---|---|
| 乐观锁 | 修改类请求在请求体中携带 `expectedVersion`；版本不一致返回 409 `COMMON_4090`，`details.currentVersion` 给出最新版本 |
| 幂等 | 创建类请求可带请求头 `Idempotency-Key`（≤ 128 字符，24 小时有效）。同一键重复请求返回首次结果；同一键但请求体不同返回 409 `COMMON_4092` |
| 消息幂等 | 发送消息使用请求体中的 `clientMsgId` |

### 0.5 权限说明

本文「权限」列的写法：

| 写法 | 含义 |
|---|---|
| 登录用户 | 任何已登录用户 |
| 项目成员 / 项目管理 | 项目任意成员 / 项目 OWNER 或 ADMIN |
| 团队成员 / 团队管理 | 团队任意有效成员 / 团队 OWNER 或 ADMIN |
| 会话成员 | 该会话的有效成员 |
| 按策略 | 由协作定义的自治权限决定（[表结构附录 18.5](phase1-db-schema.md#d18)） |
| 平台权限点 `xxx` | 需要拥有该平台权限点（如 `admin:user:manage`） |

---

<a id="a01"></a>
## 1. 通用数据对象

下文接口的响应引用以下对象，只列出字段名与说明，类型从命名可知。

**UserBrief**：`id`、`username`、`displayName`、`avatarUrl`、`department`、`status`

**MemberBrief**（团队成员简要）：`memberId`、`type`（HUMAN/AGENT）、`displayName`、`avatarUrl`、`userId`（真人）、`agentDefinitionId`（Agent）、`teamRole`、`isLeader`、`status`

**Project**：`id`、`code`、`name`、`description`、`owner`（UserBrief）、`status`、`myRole`、`teamCount`、`createdAt`、`version`

**Team**：`id`、`projectId`、`name`、`description`、`icon`、`status`、`owner`（UserBrief）、`currentVersion`（`{id, versionNo, confirmedAt}`）、`defaultConversationId`、`memberCount`、`myRole`、`hasRun`、`createdAt`、`version`

**TeamMember**：MemberBrief 全部字段 + `responsibility`、`joinedAt`、`version`；Agent 成员另有 `agentStatus`（IDLE / QUEUED / RUNNING / WAITING_APPROVAL / PAUSED）

**Conversation**：`id`、`teamId`、`teamSessionId`、`type`、`name`、`description`、`isDefault`、`status`、`responseMode`（`LEADER_MANAGED` / `MENTION_ONLY` / `HUMAN_DISCUSSION`）、`agentsCanRead`、`historyVisibility`（`ALL` / `SINCE_JOIN`，R11）、`taskId`（任务会话时）、`lastSeq`、`lastMessage`（`{id, seq, senderName, preview, createdAt}`）、`unreadCount`（0~99）、`unreadOverflow`（是否超过 99）、`mentionUnreadCount`（0~99）、`mentionUnreadOverflow`、`lastReadSeq`、`memberCount`、`version`

**Message**：`id`、`conversationId`、`seq`、`sender`（MemberBrief，系统消息为 null）、`senderType`、`type`、`interactionMode`（`NORMAL` / `ASIDE` / `FAST_ASK`）、`visibilityScope`（`CONVERSATION` / `DIRECTED` / `EPHEMERAL`）、`contextRefs`（可选：`{parentMessageIds, artifactAnchors, decisionIds}`）、`content`（结构见 [表结构附录 18.6](phase1-db-schema.md#d18)）、`mentions`（`[{targetType, memberId, displayName}]`）、`replyTo`（`{id, seq, senderName, preview}`）、`chainDepth`、`activationId`、`draftId`、`attempt`、`interrupted`、`status`（NORMAL / RECALLED）、`linkedTasks`（`[{taskId, title, status}]`）、`createdAt`。撤回消息的 `content` 为空对象。

**Task**：`id`、`rootId`、`parentId`、`depth`、`teamId`、`teamSessionId`、`title`、`description`、`completionCriteria`、`status`、`paused`、`blockedReason`、`priority`、`creator`、`businessOwner`、`assignee`、`acceptor`（均为 MemberBrief）、`acceptanceMode`、`dueAt`、`startedAt`、`completedAt`、`currentRound`、`conversationId`、`workspaceId`、`childCount`、`archived`、`createdAt`、`updatedAt`、`version`

**TaskDependency**：`id`、`upstreamTaskId`、`downstreamTaskId`、`createdAt`

**Todo**：`id`、`kind`、`title`、`content`（结构见 [表结构附录 18.7](phase1-db-schema.md#d18)）、`teamId`、`teamName`、`taskId`、`taskTitle`、`requestedBy`（MemberBrief）、`assignee`（UserBrief）、`escalateTo`（UserBrief）、`dueAt`、`overdue`、`status`、`decision`、`decisionComment`、`decidedBy`、`decidedAt`、`decidedVia`、`readAt`、`createdAt`、`version`

**AcceptanceRecord**：`id`、`taskId`、`round`、`method`、`artifactVersions`（`[{artifactId, artifactName, versionId, versionNo}]`）、`submittedBy`、`submitNote`、`status`、`reason`、`decidedBy`、`decidedAt`、`createdAt`

**FileRef**：`id`、`name`、`sizeBytes`、`mimeType`、`status`、`uploadedBy`、`createdAt`

**Artifact**：`id`、`taskId`、`rootTaskId`、`name`、`description`、`visibility`、`latestVersion`（ArtifactVersion）、`createdBy`、`createdAt`、`version`

**ArtifactVersion**：`id`、`artifactId`、`versionNo`、`sourcePath`、`contentHash`、`sizeBytes`、`mimeType`、`note`、`status`、`publishedBy`（MemberBrief）、`createdAt`

**Activation**：`id`、`requestId`、`member`（MemberBrief）、`taskId`、`providerCode`、`status`、`draftId`、`attempt`、`stopReason`、`yieldKind`、`errorCode`、`errorMessage`、`triggerSummary`（`[{triggerType, refType, refId, preview}]`）、`finalMessageId`、`inputTokens`、`outputTokens`、`activeExecMs`、`waitDurationMs`、`claimedAt`、`startedAt`、`endedAt`

**Decision**：`id`、`taskId`、`kind`（`GOAL` / `DECISION` / `CONSTRAINT` / `OPEN_CONFLICT`）、`status`（`PROPOSED` / `ACTIVE` / `SUPERSEDED`）、`humanVerified`、`title`、`content`、`reason`、`evidence`、`decidedBy`（MemberBrief）、`sourceMessageId`、`sourceMessageIds`、`createdAt`、`version`

---

<a id="a02"></a>
## 2. 认证与用户

| 方法 | 路径 | 说明 | 功能 | 权限 |
|---|---|---|---|---|
| POST | `/auth/sso/exchange` | 用 SSO 授权码换取平台令牌 | ACC-001 | 公开 |
| POST | `/auth/refresh` | 刷新访问令牌 | ACC-001 | 公开（需刷新令牌） |
| POST | `/auth/logout` | 登出，吊销刷新令牌并断开该用户 WebSocket | ACC-002 | 登录用户 |
| GET | `/me` | 当前用户信息、平台角色、权限点 | ACC-004 | 登录用户 |
| GET | `/users` | 用户检索 `?keyword=&projectId=&limit=` | ACC-006 | 登录用户 |
| GET | `/users/{id}` | 用户详情 | ACC-006 | 登录用户 |
| POST | `/ws/ticket` | 获取 WebSocket 一次性连接票据（30 秒有效） | ACC-008 | 登录用户 |

**POST /auth/sso/exchange**

```json
// 请求
{ "code": "sso-auth-code", "redirectUri": "https://teams.example.com/callback" }
// 响应 data
{ "accessToken": "…", "accessTokenExpiresIn": 1800, "refreshToken": "…", "refreshTokenExpiresIn": 1209600,
  "user": { "id": "…", "displayName": "张三", "…": "…" } }
```

**POST /auth/refresh**：请求 `{ "refreshToken": "…" }`，响应同上（刷新令牌轮换）。

**GET /me** 响应 data：`UserBrief` + `email`、`roles`（如 `["ADMIN"]`）、`permissions`（权限点列表）。

**POST /ws/ticket** 响应 data：`{ "ticket": "…", "expiresIn": 30, "url": "wss://teams.example.com/ws" }`。

---

<a id="a03"></a>
## 3. 项目

| 方法 | 路径 | 说明 | 功能 | 权限 |
|---|---|---|---|---|
| POST | `/projects` | 新建项目，创建者成为 OWNER | PRJ-001 | 平台权限点 `project:create` |
| GET | `/projects` | 我参与的项目 `?status=&keyword=` | PRJ-003 | 登录用户 |
| GET | `/projects/{id}` | 项目详情 | PRJ-004 | 项目成员 |
| PATCH | `/projects/{id}` | 修改名称、描述 | PRJ-002 | 项目管理 |
| POST | `/projects/{id}:archive` | 归档项目（项目下没有启用中的团队时才允许） | PRJ-005 | 项目 OWNER |
| POST | `/projects/{id}:unarchive` | 取消归档 | PRJ-005 | 项目 OWNER |
| GET | `/projects/{id}/members` | 项目成员列表 | PRJ-006 | 项目成员 |
| POST | `/projects/{id}/members` | 批量添加成员 | PRJ-006 | 项目管理 |
| PATCH | `/projects/{id}/members/{userId}` | 修改成员角色 | PRJ-008 | 项目 OWNER |
| DELETE | `/projects/{id}/members/{userId}` | 移除成员（同时移出该项目下所有团队） | PRJ-007 | 项目管理 |

```json
// POST /projects
{ "code": "CONN-AUTH", "name": "连接器授权改造", "description": "…" }
// POST /projects/{id}/members
{ "members": [ { "userId": "…", "role": "MEMBER" } ] }
// PATCH /projects/{id}
{ "name": "…", "description": "…", "expectedVersion": 3 }
```

---

<a id="a04"></a>
## 4. 团队与成员

### 4.1 团队

| 方法 | 路径 | 说明 | 功能 | 权限 |
|---|---|---|---|---|
| POST | `/teams` | 新建团队（草稿），同时创建默认群组与 Team Workspace | TM-001 | 项目管理 |
| GET | `/teams` | 团队列表 `?projectId=&status=&scope=MINE\|MANAGED\|PROJECT&keyword=` | TM-005 | 登录用户 |
| GET | `/teams/{id}` | 团队详情 | TM-006 | 团队成员 / 项目成员 |
| PATCH | `/teams/{id}` | 修改名称、描述、图标 | TM-002 | 团队管理 |
| DELETE | `/teams/{id}` | 删除团队（仅限从未运行过的团队） | TM-011 | 团队 OWNER |
| POST | `/teams/{id}:validate` | 配置校验，返回问题列表 | TM-030 | 团队管理 |
| POST | `/teams/{id}/versions` | 确认并生成新版本；草稿团队首次确认后进入 ENABLED | TM-031 | 团队管理 |
| GET | `/teams/{id}/versions` | 版本列表 | TM-031 | 团队成员 |
| GET | `/teams/{id}/versions/{versionId}` | 版本详情（含快照） | TM-031 | 团队成员 |
| POST | `/teams/{id}:disable` | 停用：不能再创建新任务，已有任务继续 | TM-007 | 团队管理 |
| POST | `/teams/{id}:enable` | 重新启用 | TM-008 | 团队管理 |
| POST | `/teams/{id}:archive` | 归档：要求没有进行中的任务；团队所有会话转为只读并推送 `CONV_UPDATED{fields:["status"]}`（R14） | TM-009 | 团队 OWNER |

```json
// POST /teams
{ "projectId": "…", "name": "接口改造小组", "description": "…", "icon": "rocket" }

// POST /teams/{id}:validate 响应 data
{ "valid": false, "issues": [
  { "level": "ERROR", "code": "NO_LEADER", "message": "团队中有 Agent 成员时必须设置 Leader" },
  { "level": "WARN", "code": "AGENT_NO_RESPONSIBILITY", "memberId": "…", "message": "Agent 成员未填写职责" } ] }

// POST /teams/{id}/versions
{ "remark": "新增测试 Agent", "expectedVersion": 7 }
```

### 4.2 成员

| 方法 | 路径 | 说明 | 功能 | 权限 |
|---|---|---|---|---|
| GET | `/teams/{id}/members` | 成员列表 `?type=HUMAN\|AGENT&status=` | TM-027 | 团队成员 |
| GET | `/teams/{id}/members/{memberId}` | 成员详情（含参与的任务数、近期 Activation 数） | TM-027 | 团队成员 |
| POST | `/teams/{id}/members` | 批量添加成员（真人或 Agent） | TM-020、021 | 团队管理 |
| PATCH | `/teams/{id}/members/{memberId}` | 修改显示名、角色、职责 | TM-023、024 | 团队管理 |
| POST | `/teams/{id}/members/{memberId}:setLeader` | 设为 Leader（原 Leader 自动取消） | TM-025 | 团队管理 |
| POST | `/teams/{id}:clearLeader` | 取消 Leader | TM-025 | 团队管理 |
| DELETE | `/teams/{id}/members/{memberId}` | 移除成员；返回其未完成的任务与待办，供前端提示转交 | TM-022 | 团队管理 |

```json
// POST /teams/{id}/members
{ "members": [
  { "type": "HUMAN", "userId": "…", "teamRole": "MEMBER", "responsibility": "需求确认与验收" },
  { "type": "AGENT", "agentDefinitionId": "…", "displayName": "开发 A", "responsibility": "实现接口" } ] }

// DELETE /teams/{id}/members/{memberId} 响应 data
{ "removed": true, "pendingTasks": [ { "taskId": "…", "title": "…" } ], "pendingTodos": [ { "todoId": "…", "title": "…" } ] }
```

---

<a id="a05"></a>
## 5. Agent 定义与提供方（管理）

| 方法 | 路径 | 说明 | 功能 | 权限 |
|---|---|---|---|---|
| GET | `/agent-providers` | 执行提供方列表与能力 | AG-062 | 登录用户 |
| PATCH | `/agent-providers/{code}` | 修改提供方状态与配置 | AG-062 | 平台权限点 `admin:agent:manage` |
| GET | `/agent-definitions` | Agent 定义列表 `?status=&keyword=`（普通用户只能看到 ACTIVE） | AG-060 | 登录用户 |
| GET | `/agent-definitions/{id}` | 详情（含当前版本配置） | AG-060 | 登录用户 |
| POST | `/agent-definitions` | 新建 Agent 定义（同时生成版本 1） | AG-060 | `admin:agent:manage` |
| PATCH | `/agent-definitions/{id}` | 修改名称、描述、头像 | AG-060 | `admin:agent:manage` |
| POST | `/agent-definitions/{id}/versions` | 修改运行配置，生成新版本 | AG-061 | `admin:agent:manage` |
| GET | `/agent-definitions/{id}/versions` | 版本列表 | AG-061 | `admin:agent:manage` |
| POST | `/agent-definitions/{id}:copy` | 复制为新定义 | AG-060 | `admin:agent:manage` |
| POST | `/agent-definitions/{id}:disable` / `:enable` | 停用 / 启用 | AG-060 | `admin:agent:manage` |

```json
// POST /agent-definitions
{ "name": "Java 开发工程师", "description": "负责 Spring Boot 接口开发与单元测试", "avatarUrl": "…",
  "providerCode": "OPENCODE_ACP",
  "config": {
    "model": "gateway/claude-sonnet",
    "instructions": "你是团队中的 Java 开发工程师……",
    "toolPolicy": { "default": "ask", "rules": [ { "tool": "edit", "decision": "allow" } ] },
    "extraMcpServers": [],
    "limits": { "maxTurnSeconds": 1800, "maxTokensPerTurn": 200000, "maxConcurrentSessions": 10 },
    "autoPostOutput": true } }
// POST /agent-definitions/{id}/versions
{ "config": { … 同上 … }, "changeNote": "收紧 bash 权限", "expectedVersion": 2 }
```

---

<a id="a06"></a>
## 6. 会话（IM）

| 方法 | 路径 | 说明 | 功能 | 权限 |
|---|---|---|---|---|
| GET | `/conversations` | 我的会话列表 `?teamId=&type=&status=ACTIVE\|ARCHIVED&cursor=`，按最后消息时间倒序 | IM-003 | 登录用户 |
| GET | `/conversations/{id}` | 会话详情 | IM-004 | 会话成员 |
| POST | `/teams/{teamId}/conversations` | 在团队下新建主题群组（同时创建 DISCUSSION 协作会话） | IM-001 | 团队管理 |
| PATCH | `/conversations/{id}` | 重命名、修改描述；生成系统消息 | IM-005 | 团队管理 |
| PATCH | `/conversations/{id}/response-mode` | 切换会话响应模式（如开启/关闭人工讨论模式与 `agentsCanRead`） | IM-015 / AG-001 | 会话真人成员 / 团队管理 |
| POST | `/conversations/{id}:archive` | 归档（只读）；推送 `KICK(reason=ARCHIVED)` 与 `CONV_UPDATED{fields:["status"]}`；已归档会话仍允许重新 `SUB`（`readOnly:true`）（R14） | IM-010 | 团队管理 |
| POST | `/conversations/{id}:unarchive` | 取消归档；推送 `CONV_UPDATED{fields:["status"]}`（R14） | IM-011 | 团队管理 |
| GET | `/conversations/{id}/members` | 成员列表，含在线状态、Agent 执行状态与 `joinedSeq`（R11） | IM-007 | 会话成员 |
| POST | `/conversations/{id}/members` | 添加成员（必须是团队成员；成员重新加入时复用原记录，若会话 `historyVisibility=SINCE_JOIN`，则将 `joinedSeq` 与已读游标重置为当前 `lastSeq`）（R14） | IM-008 | 团队管理 |
| DELETE | `/conversations/{id}/members/{memberId}` | 移除成员；立即推送 KICK | IM-008 | 团队管理 |
| POST | `/conversations/{id}:read` | 上报已读 `{ "seq": 1024 }`（也可通过 WS `READ` 帧） | IM-032 | 会话成员 |
| GET | `/conversations/unread-summary` | 全部会话未读汇总：`{ totalUnread, totalOverflow, mentionUnread, mentionOverflow }` | IM-032 | 登录用户 |

```json
// POST /teams/{teamId}/conversations
{ "name": "前端联调", "description": "…", "memberIds": [ "…", "…" ] }
// PATCH /conversations/{id}
{ "name": "…", "description": "…", "expectedVersion": 2 }
// PATCH /conversations/{id}/response-mode
{ "responseMode": "HUMAN_DISCUSSION", "agentsCanRead": false, "expectedVersion": 2 }
```

未读数规则：`unreadCount` 最大为 99，超过时为 99 且 `unreadOverflow = true`，前端按「≤ 99 显示数字，> 99 显示 99」展示。已读游标规则（R9）：发送消息时服务端将发送者自身游标推进至 `GREATEST(旧值, 新 seq)`；成员加入时游标初始化为 `joinedSeq`；处理已读上报（HTTP `:read` 或 WS `READ`）时取 `LEAST(GREATEST(旧值, 上报值), lastSeq)`，处理后向本人的其他在线端推送 `UNREAD`。

---

<a id="a07"></a>
## 7. 消息（IM）

| 方法 | 路径 | 说明 | 功能 | 权限 |
|---|---|---|---|---|
| POST | `/conversations/{id}/messages` | 发送消息 | IM-020 ~ 023 | 会话成员（会话未归档） |
| GET | `/conversations/{id}/messages` | 拉取历史 | IM-026、028 | 会话成员 |
| GET | `/conversations/{id}/messages/{messageId}` | 单条消息 | IM-026 | 会话成员 |
| GET | `/conversations/{id}/messages:around` | 以某条消息为中心拉取上下文 `?seq=&before=20&after=20`（搜索跳转用） | SR-004 | 会话成员 |
| POST | `/messages/{messageId}:recall` | 撤回（发送者在时间窗口内；团队管理员不受时间限制）；同事务追加占新 `seq` 的墓碑消息（R4） | IM-030 | 发送者 / 团队管理 |
| POST | `/messages:toTask` | 选定消息创建任务（**必须**携带请求头 `Idempotency-Key`，R12） | IM-035 | 团队成员 |
| POST | `/messages:linkTask` | 选定消息关联到已有任务 | TK-013 | 团队成员 |
| GET | `/messages/{messageId}/route-decision` | 该消息的路由决策 | AG-001、OPS-007 | 会话成员 |
| GET | `/me/mentions` | @我的消息（跨会话）`?unreadOnly=&cursor=` | PW-004 | 登录用户 |

**POST /conversations/{id}/messages**

```json
// 请求
{ "clientMsgId": "c-7f3a…",                 // 必填，客户端生成，用于幂等
  "type": "MARKDOWN",                         // TEXT / MARKDOWN / FILE / IMAGE
  "interactionMode": "NORMAL",                // 可选，默认 NORMAL；ASIDE（仅群聊不唤 Agent）/ FAST_ASK（预留）
  "content": { "markdown": "@开发A 把接口改成分页" },
  "mentions": [ { "targetType": "MEMBER", "memberId": "…" } ],   // 只有这里列出的才会触发
  "replyToMessageId": null,
  "contextRefs": { "parentMessageIds": [], "artifactAnchors": [], "decisionIds": [] } } // 可选
// 响应 data：Message（含服务端分配的 seq）
```

文件消息：先按第 10.1 节上传得到 `fileId`，再发送 `{ "type": "FILE", "content": { "fileId": "…", "caption": "…" } }`。`clientMsgId` 去重命中但目标会话不同时，返回 409 `COMMON_4092`（R3）。

撤回规则（R4）：`POST /messages/{messageId}:recall` 在同一事务中将原消息置为 `RECALLED` 并追加一条墓碑消息（`type=SYSTEM`、`interactionMode=ASIDE`、`content={ "event": "MESSAGE_RECALLED", "params": { "messageId": "…", "seq": 1024 } }`），占用一个新的 `seq`，确保断线补齐最终必达；`PUSH{event:"RECALLED"}` 保留，仅起实时加速作用。

**GET /conversations/{id}/messages**

| 参数 | 说明 |
|---|---|
| `afterSeq` | 取大于该 seq 的消息，升序（补齐空洞、断线重连） |
| `beforeSeq` | 取小于该 seq 的消息，倒序（向上翻历史） |
| `limit` | 默认 50，最大 200 |

两者都不传时返回最新 50 条。响应 data：`{ "items": [Message], "nextSeq": 1029, "hasMore": true, "lastSeq": 1030 }`（R2）。`nextSeq` 表示本次已扫描到的最大 `seq`（含该条），客户端下次以 `afterSeq=nextSeq` 继续拉取；`nextSeq` 仅在 `afterSeq` 模式和不带参数时返回，`beforeSeq` 模式使用本页最小的 `seq` 继续向上翻页（R2）。服务端对当前用户无权查看或已过滤的消息自动跳过但仍推进 `nextSeq`，客户端以 `nextSeq` 更新本地游标，避免出现序列空洞死循环。对 `SINCE_JOIN` 会话，加入之前的消息不返回。

**POST /messages:toTask**（必须携带请求头 `Idempotency-Key`，R12）

```json
{ "conversationId": "…", "messageIds": ["…", "…"], "fileIds": ["…"],
  "task": { "teamId": "…", "title": "接口改为分页", "description": "…", "businessOwnerMemberId": "…",
            "assigneeMemberId": "…", "acceptorMemberId": "…", "acceptanceMode": "MANUAL",
            "priority": "HIGH", "dueAt": "2027-01-20T10:00:00+08:00" } }
// 响应 data：Task（同时在原消息处生成任务卡）
```

**POST /messages:linkTask**：`{ "conversationId": "…", "messageIds": ["…"], "fileIds": [], "taskId": "…" }`。

---

<a id="a08"></a>
## 8. 任务

### 8.1 基础操作

| 方法 | 路径 | 说明 | 功能 | 权限 |
|---|---|---|---|---|
| POST | `/tasks` | 新建根任务：同时创建任务会话、协作会话、Task Workspace、运行快照 | TK-001 | 团队成员（团队为 ENABLED） |
| POST | `/tasks/{id}/subtasks` | 新建子任务 | TK-003 | 按策略 |
| GET | `/tasks` | 任务列表 `?teamId=&rootOnly=&status=&assigneeMemberId=&priority=&archived=&keyword=&sort=dueAt\|updatedAt\|priority&cursor=` | TK-006 | 团队成员 |
| GET | `/tasks/{id}` | 任务详情 | TK-007 | 团队成员 |
| GET | `/tasks/{id}/graph` | 任务图：根任务下全部任务与依赖 `{ tasks: [Task], dependencies: [TaskDependency] }` | TW-021 | 团队成员 |
| PATCH | `/tasks/{id}` | 修改标题（重命名）、描述、完成条件、优先级、期限 | TK-004 | 创建者 / 执行者 / 团队管理 / Leader |
| DELETE | `/tasks/{id}` | 删除：仅限未开始、无下游依赖的子任务 | TK-005 | 创建者 / 团队管理 |
| POST | `/tasks/{id}:archive` | 归档（仅终态根任务，同时归档任务会话与 Workspace，并推送 `CONV_UPDATED{fields:["status"]}`，R14） | TK-011 | 团队管理 / 业务负责人 |
| GET | `/tasks/{id}/change-logs` | 变更历史 `?cursor=` | TK-010 | 团队成员 |
| GET | `/tasks/{id}/source-messages` | 来源与关联的消息（按查看者权限过滤；源消息撤回后仍保留关联并返回 `status=RECALLED`，R12） | TW-031 | 团队成员 |

```json
// POST /tasks
{ "teamId": "…", "title": "飞书连接器授权改造", "description": "…", "completionCriteria": "…",
  "businessOwnerMemberId": "…", "assigneeMemberId": "…(可为 Leader Agent)", "acceptorMemberId": "…",
  "acceptanceMode": "MANUAL", "priority": "HIGH", "dueAt": "…", "autoStart": true }

// POST /tasks/{id}/subtasks
{ "title": "接口分页改造", "description": "…", "assigneeMemberId": "…", "acceptorMemberId": "…",
  "acceptanceMode": "SELF", "priority": "MEDIUM", "dueAt": "…", "dependsOn": ["…"] }

// PATCH /tasks/{id}
{ "title": "…", "description": "…", "completionCriteria": "…", "priority": "URGENT", "dueAt": "…", "expectedVersion": 4 }
```

### 8.2 分配与认领

| 方法 | 路径 | 说明 | 功能 | 权限 |
|---|---|---|---|---|
| POST | `/tasks/{id}:assign` | 分配执行者 `{ assigneeMemberId, expectedVersion }`；分配给 Agent 时写入其 Mailbox | TK-020 | 按策略 |
| POST | `/tasks/{id}:claim` | 认领（当前无执行者时） `{ expectedVersion }` | TK-021 | 团队成员 |
| POST | `/tasks/{id}:unclaim` | 放弃认领 `{ expectedVersion }` | TK-022 | 当前执行者 |
| POST | `/tasks/{id}:changeOwner` | 变更业务负责人 `{ businessOwnerMemberId, expectedVersion }` | TK-025 | 团队管理 / 业务负责人 |
| POST | `/tasks/{id}:changeAcceptor` | 变更验收人 `{ acceptorMemberId, expectedVersion }` | TK-026 | 团队管理 / 业务负责人 |

### 8.3 依赖

| 方法 | 路径 | 说明 | 功能 | 权限 |
|---|---|---|---|---|
| POST | `/tasks/{id}/dependencies` | 添加前置任务 `{ upstreamTaskId }`；会形成环时返回 422 `TASK_4221` | TK-030 | 按策略 |
| DELETE | `/tasks/{id}/dependencies/{dependencyId}` | 删除依赖 | TK-031 | 按策略 |

### 8.4 状态流转

所有状态接口请求体都带 `expectedVersion`；非法转换返回 422 `TASK_4220`，`details` 给出当前状态与允许的动作。

| 方法 | 路径 | 说明 | 功能 | 权限 |
|---|---|---|---|---|
| POST | `/tasks/{id}:start` | 未开始 → 进行中（前置依赖均完成时） | TK-040 | 执行者 / 团队管理 |
| POST | `/tasks/{id}:block` | 标记阻塞 `{ reason }` | TK-041 | 执行者 |
| POST | `/tasks/{id}:unblock` | 解除阻塞 | TK-041 | 执行者 / 团队管理 |
| POST | `/tasks/{id}:submit` | 提交成果 `{ artifactVersionIds: [], note }`；`SELF` 模式直接完成，`MANUAL` 模式生成验收待办 | TK-043 | 执行者 |
| POST | `/tasks/{id}:pause` | 暂停（根任务暂停时整棵任务图暂停调度；同事务将会话内 `chain_depth>0` 的 READY 待办置为 CANCELLED、通过 ControlService 取消运行中 Turn，暂停期间拒绝链式唤醒并记 `gd_guard_event`，R27）`{ reason }` | TK-044 | 团队管理 / 业务负责人 |
| POST | `/tasks/{id}:resume` | 恢复，重新检查依赖（同时解除暂停期间的链式唤醒拦截，R27） | TK-044 | 同上 |
| POST | `/tasks/{id}:cancel` | 取消，级联取消未完成的子任务与未领取的 Agent 待办（同事务将 `chain_depth>0` 的 READY 待办置为 CANCELLED、通过 ControlService 取消运行中 Turn 并拒绝后续链式唤醒，R27）`{ reason }` | TK-045 | 团队管理 / 业务负责人 / 创建者 |
| POST | `/tasks/{id}:fail` | 标记失败 `{ reason }` | TK-046 | 团队管理 |
| GET | `/tasks/{id}/allowed-actions` | 当前用户对该任务可执行的动作列表（前端控制按钮） | — | 团队成员 |

**`:submit` 的响应 data**：`{ "task": Task, "acceptanceRecord": AcceptanceRecord, "todoId": "…"(MANUAL 时) }`。

### 8.5 决策记录（轻量活共识黑板）

| 方法 | 路径 | 说明 | 功能 | 权限 |
|---|---|---|---|---|
| GET | `/tasks/{id}/decisions` | 决策/共识列表 `?status=ACTIVE&kind=` | TW-026 | 团队成员 |
| POST | `/tasks/{id}/decisions` | 记录决策/约束 `{ kind, title, content, reason, evidence, sourceMessageId, sourceMessageIds, humanVerified? }`（真人提交默认 `humanVerified=true`，Agent 仅可提交 `false`） | TW-026 | 团队成员 |
| PATCH | `/decisions/{id}` | 更新内容、确认锁定 `humanVerified` 或置为 `SUPERSEDED` `{ content?, status?, humanVerified?, expectedVersion }`；已锁定条目禁止 Agent 覆写（返回 `DEC_4221`） | TW-026 | 真人团队成员 / 团队管理 |

---

<a id="a09"></a>
## 9. 待办、审批与验收

| 方法 | 路径 | 说明 | 功能 | 权限 |
|---|---|---|---|---|
| GET | `/me/todos` | 我的待办 `?status=OPEN\|DECIDED\|EXPIRED\|VOIDED&kind=&teamId=&overdue=&cursor=`（R29），按紧急程度与期限排序 | PW-002、TD-002 | 登录用户 |
| GET | `/me/todos/summary` | 各类待办数量 `{ open, overdue, byKind: {APPROVAL: 2, …} }` | PW-001 | 登录用户 |
| GET | `/todos/{id}` | 待办详情 | TD-002 | 处理人 / 团队管理 |
| POST | `/todos/{id}:decide` | 处理待办（审批、验收、确认、工具权限） | TD-003、021、033 | 处理人 |
| POST | `/todos/{id}:answer` | 回答 Agent 的提问 | TD-004 | 处理人 |
| POST | `/todos/{id}:read` | 标记已读 | TD-008 | 处理人 |
| POST | `/tasks/{id}/approvals` | 人发起审批 `{ assigneeUserId, title, action, scope, reason, dueAt }` | TD-020 | 团队成员 |
| GET | `/tasks/{id}/acceptance-records` | 验收记录（全部轮次） | TD-037 | 团队成员 |

**POST /todos/{id}:decide**

```json
{ "decision": "REJECT",            // 取值按 kind：
                                    // APPROVAL / ACCEPTANCE：APPROVE | REJECT
                                    // GUARD_CONFIRM：CONTINUE | STOP
                                    // TOOL_PERMISSION：ALLOW_ONCE | ALLOW_ALWAYS | REJECT_ONCE | REJECT_ALWAYS
  "comment": "分页参数命名不符合规范，请改为 pageNo/pageSize",   // REJECT 时必填
  "via": "WORKBENCH",               // WORKBENCH / IM_CARD
  "expectedVersion": 0 }
```

规则：只有状态为 `OPEN` 且版本一致时成功；已被处理返回 409 `TODO_4091`，`details` 返回已有的决定，前端刷新卡片；已作废（如关联 Activation 进入终态时同事务将 OPEN 权限待办作废，`void_reason='ACTIVATION_ENDED'`，决定 `source='VOIDED'`）或已过期返回 422 `TODO_4221`（R21）。

**POST /todos/{id}:answer**：`{ "answer": "退货口径以财务系统为准", "via": "IM_CARD", "expectedVersion": 0 }`。

---

<a id="a10"></a>
## 10. 文件、Workspace 与产物

### 10.1 文件上传与下载（经公司文件管理服务）

| 方法 | 路径 | 说明 | 功能 | 权限 |
|---|---|---|---|---|
| POST | `/files:initUpload` | 申请上传，返回文件管理服务的预签名上传地址 | FA-004、IM-023 | 对目标范围有写权限 |
| POST | `/files/{id}:completeUpload` | 上传完成确认，Teams 校验大小与哈希后置为 READY | FA-004 | 上传者 |
| GET | `/files/{id}` | 文件信息 | FA-004 | 对所属范围有读权限 |
| GET | `/files/{id}:downloadUrl` | 获取短期下载地址 | FA-004 | 同上 |

```json
// POST /files:initUpload
{ "scopeType": "MESSAGE", "scopeId": "<conversationId>", "name": "需求.docx", "sizeBytes": 102400,
  "mimeType": "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "sha256": "…" }
// 响应 data
{ "fileId": "…", "uploadUrl": "https://filemgr…", "uploadMethod": "PUT", "uploadHeaders": { }, "expiresIn": 600 }
```

大文件分片由文件管理服务的协议决定，Teams 透传其返回的分片信息。

### 10.2 Workspace

| 方法 | 路径 | 说明 | 功能 | 权限 |
|---|---|---|---|---|
| GET | `/workspaces/{id}` | Workspace 信息 | FA-001、003 | 团队成员 |
| GET | `/workspaces/{id}/tree` | 列目录 `?path=/&depth=1` | FA-001、003 | 团队成员 |
| GET | `/workspaces/{id}/files:content` | 预览文本文件 `?path=`（≤ 1 MB） | FA-003 | 团队成员 |
| GET | `/workspaces/{id}/files:download` | 下载文件 `?path=`（直接返回文件流） | FA-003 | 团队成员 |
| POST | `/workspaces/{id}/files:upload` | 上传到 Workspace（multipart，`path` + `file`，≤ 配置上限） | FA-001 | 对路径有写权限 |
| POST | `/workspaces/{id}/folders` | 新建目录 `{ path }` | FA-001 | 对路径有写权限 |
| POST | `/workspaces/{id}/files:move` | 重命名 / 移动 `{ fromPath, toPath }` | FA-001 | 对两个路径都有写权限，且未被锁定 |
| DELETE | `/workspaces/{id}/files` | 删除 `?path=` | FA-001 | 对路径有写权限，且未被锁定 |
| GET | `/workspaces/{id}/locks` | 当前文件锁 | FA-005 | 团队成员 |
| POST | `/workspaces/{id}/locks` | 人工获取文件锁 `{ path, ttlSeconds }` | FA-005 | 对路径有写权限 |
| DELETE | `/workspaces/{id}/locks/{lockId}` | 释放锁（持有者）或强制释放（团队管理） | FA-005 | 持有者 / 团队管理 |

`tree` 响应项：`{ path, name, isDir, sizeBytes, modifiedAt, lock: { lockId, holder, expiresAt } | null, writable }`。

### 10.3 产物

| 方法 | 路径 | 说明 | 功能 | 权限 |
|---|---|---|---|---|
| GET | `/tasks/{id}/artifacts` | 任务的产物 `?includeSubtasks=true` | TW-025 | 团队成员 |
| POST | `/tasks/{id}/artifacts:publish` | 从 Workspace 文件发布产物版本（产物不存在时创建） | FA-008 | 任务执行者 / 团队成员 |
| GET | `/artifacts/{id}` | 产物详情 | FA-009 | 按可见范围 |
| PATCH | `/artifacts/{id}` | 修改描述、可见范围 | FA-011 | 创建者 / 团队管理 |
| GET | `/artifacts/{id}/versions` | 版本列表 | FA-009 | 按可见范围 |
| GET | `/artifact-versions/{versionId}:downloadUrl` | 版本下载地址 | FA-012 | 按可见范围 |

```json
// POST /tasks/{id}/artifacts:publish（需带 Idempotency-Key）
{ "workspaceId": "…", "sourcePath": "/members/…/design.md", "artifactName": "接口设计文档",
  "artifactId": null, "note": "补充分页参数说明", "visibility": "TEAM" }
// 响应 data：{ "artifact": Artifact, "version": ArtifactVersion }
```

---

<a id="a11"></a>
## 11. Agent 执行与控制

| 方法 | 路径 | 说明 | 功能 | 权限 |
|---|---|---|---|---|
| GET | `/tasks/{id}/activations` | 任务下的执行记录 `?memberId=&status=&cursor=` | TW-027 | 团队成员 |
| GET | `/conversations/{id}/activations` | 会话中的执行记录（群聊中 @Agent 产生的） | TW-027 | 会话成员 |
| GET | `/activations/{id}` | 执行详情：触发来源、状态时间线、工具调用摘要、权限决策、用量 | TW-027 | 团队成员 |
| GET | `/activations/{id}/stream-snapshot` | 进行中执行的流式草稿快照（断线续看） | IM-043 | 会话成员 |
| POST | `/activations/{id}:cancel` | 取消进行中的执行 `{ reason }`（同事务将该会话内 `chain_depth>0` 的 READY 待办置为 CANCELLED，并通过 ControlService 取消运行中 Turn，R27） | AG-041 | 团队管理 / 任务业务负责人 / 触发者 |
| POST | `/teams/{teamId}/members/{memberId}:pause` | 暂停 Agent 成员（不再唤醒；同事务将 `chain_depth>0` 的 READY 待办置为 CANCELLED、取消运行中 Turn，暂停期间拒绝链式唤醒，恢复即解除，R27）`{ scope: "TEAM"\|"SESSION", teamSessionId, reason }` | AG-040 | 团队管理 |
| POST | `/teams/{teamId}/members/{memberId}:resume` | 恢复 Agent 成员 | AG-040 | 团队管理 |
| GET | `/teams/{teamId}/members/{memberId}/runtime` | Agent 运行状态：各成员会话、Mailbox 积压、当前执行 | TW-004 | 团队成员 |
| GET | `/member-sessions/{id}/permission-rules` | 会话级「总是允许 / 拒绝」规则 | AG-066 | 团队成员 |
| DELETE | `/member-sessions/{id}/permission-rules/{ruleId}` | 撤销规则 | AG-066 | 团队管理 / 规则创建人 |
| GET | `/teams/{teamId}/guard-events` | 防护拦截记录 `?teamSessionId=&cursor=` | AG-044 | 团队成员 |

`GET /activations/{id}` 响应 data：`Activation` + `timeline`（`[{status, at}]`）、`toolCalls`（`[{toolCallId, title, kind, status, startedAt, endedAt}]`）、`permissionDecisions`（`[{toolKind, title, decision, source, decidedBy, decidedAt}]`）。数据来源说明（R23）：`timeline` 由 `mb_activation` 的各阶段时间戳组装，`toolCalls` 取自 `AGENT_OUTPUT` 消息的 `content`，`permissionDecisions` 取自 `agt_permission_decision`；完整的逐事件流式进度仅在 Redis 中保留 10 分钟，超过后仅返回持久化摘要。

`GET /activations/{id}/stream-snapshot` 响应 data（R5）：`{ "draftId": "…", "activationId": "…", "attempt": 1, "text": "…", "lastDeltaSeq": 12, "toolCalls": [{ "toolCallId": "…", "title": "…", "kind": "…", "status": "…", "summary": "…" }], "plan": [{ "content": "…", "status": "…", "priority": "…" }], "status": "STREAMING|ENDED|ABORTED" }`。

---

<a id="a12"></a>
## 12. 工作台与看板

| 方法 | 路径 | 说明 | 功能 | 权限 |
|---|---|---|---|---|
| GET | `/me/workbench` | 个人工作台首页聚合 | PW-001 | 登录用户 |
| GET | `/me/tasks` | 我的任务 `?role=ASSIGNEE\|OWNER\|ACCEPTOR\|PARTICIPANT&status=&cursor=` | PW-005、006 | 登录用户 |
| GET | `/me/teams` | 我的团队与角色 | PW-008 | 登录用户 |
| GET | `/teams/{id}/overview` | 团队主页概览 | TW-001 | 团队成员 |
| GET | `/teams/{id}/board` | 团队任务看板（按状态分组）`?rootOnly=true&assigneeMemberId=&priority=` | TW-002 | 团队成员 |
| GET | `/teams/{id}/members/status` | 成员状态面板 | TW-004 | 团队成员 |
| GET | `/tasks/{id}/workspace-view` | 任务工作台头部聚合：目标、三类负责人、状态、「现在等谁做什么」、阻塞原因、用量 | TW-020、029、030 | 团队成员 |
| GET | `/tasks/{id}/usage` | 任务用量明细 `?groupBy=MEMBER\|DAY` | TW-030 | 团队成员 |
| GET | `/tasks/{id}/events` | 任务事件流 `?cursor=` | EV-002 | 团队成员 |
| GET | `/tasks/{id}/context` | 共享上下文：目标、决策、产物引用、最近摘要 | CX-001 | 团队成员 |

**GET /me/workbench** 响应 data：

```json
{ "todoSummary": { "open": 5, "overdue": 1 },
  "mentionUnread": 3, "mentionOverflow": false,
  "dueSoonTasks": [ Task ], "runningTasks": [ Task ],
  "recentConversations": [ Conversation ] }
```

**GET /tasks/{id}/workspace-view** 响应 data：

```json
{ "task": Task,
  "waitingFor": [ { "type": "TODO", "todoId": "…", "who": UserBrief, "what": "验收 接口设计文档 v2", "dueAt": "…" },
                  { "type": "AGENT", "memberId": "…", "who": "开发 A", "what": "正在执行：实现分页接口" } ],
  "blocked": { "reason": "等待前置任务：数据库表设计", "upstreamTaskIds": ["…"] },
  "usage": { "inputTokens": 120000, "outputTokens": 30000, "turns": 14 },
  "counts": { "subtasks": 6, "completedSubtasks": 3, "artifacts": 2, "openTodos": 1 } }
```

---

<a id="a13"></a>
## 13. 通知

| 方法 | 路径 | 说明 | 功能 | 权限 |
|---|---|---|---|---|
| GET | `/me/notifications` | 通知列表 `?unreadOnly=&cursor=` | NT-002 | 登录用户 |
| GET | `/me/notifications/unread-count` | 未读数（≤ 99 规则同会话） | NT-002 | 登录用户 |
| POST | `/me/notifications/{id}:read` | 标记已读 | NT-002 | 登录用户 |
| POST | `/me/notifications:readAll` | 全部已读 | NT-002 | 登录用户 |

实时提醒通过 WebSocket `NOTIFY` 帧推送（第 17 章）。

---

<a id="a14"></a>
## 14. 搜索

| 方法 | 路径 | 说明 | 功能 | 权限 |
|---|---|---|---|---|
| GET | `/conversations/{id}/messages:search` | 会话内搜索 `?keyword=&senderMemberId=&from=&to=&cursor=`；返回命中消息（含 seq，用于跳转） | SR-002、004 | 会话成员 |
| GET | `/tasks:search` | 任务搜索 `?keyword=&teamId=&cursor=`（只返回有权限的团队中的任务） | SR-003 | 登录用户 |

---

<a id="a15"></a>
## 15. 管理后台

管理后台接口统一前缀 `/api/v1/admin`，使用页码分页。

| 方法 | 路径 | 说明 | 功能 | 权限点 |
|---|---|---|---|---|
| GET | `/admin/users` | 用户列表 `?keyword=&status=&role=` | AD-002 | `admin:user:manage` |
| POST | `/admin/users/{id}:disable` | 停用用户（踢下线、吊销令牌、待办转升级人） | AD-002、ACC-009 | `admin:user:manage` |
| POST | `/admin/users/{id}:enable` | 启用用户 | AD-002 | `admin:user:manage` |
| PUT | `/admin/users/{id}/roles` | 设置平台角色 `{ roles: ["ADMIN"] }` | AD-002 | `admin:user:manage` |
| POST | `/admin/users/{id}:forceLogout` | 强制下线 | AD-002 | `admin:user:manage` |
| GET | `/admin/roles` | 角色列表与权限点 | AD-003 | `admin:role:manage` |
| POST | `/admin/roles` | 新建自定义角色 `{ code, name, description, permissions: [] }` | AD-003 | `admin:role:manage` |
| PATCH | `/admin/roles/{code}` | 修改角色与权限点 | AD-003 | `admin:role:manage` |
| DELETE | `/admin/roles/{code}` | 删除自定义角色 | AD-003 | `admin:role:manage` |
| GET | `/admin/permissions` | 全部权限点字典 | AD-003 | `admin:role:manage` |
| GET | `/admin/configs` | 系统配置列表 | AD-011 | `admin:config:manage` |
| PUT | `/admin/configs/{key}` | 修改配置（含 `guard.default` 全局防护参数）`{ value, expectedVersion }` | AD-007、011 | `admin:config:manage` |
| GET | `/admin/audit-logs` | 审计日志 `?actorId=&action=&resourceType=&resourceId=&from=&to=` | AD-009 | `audit:read` |
| GET | `/admin/audit-logs:export` | 导出 CSV（异步，返回下载地址） | AD-009 | `audit:read` |

Agent 定义与提供方的管理接口见第 5 章。

---

<a id="a16"></a>
## 16. 运维观测

统一前缀 `/api/v1/ops`，需要权限点 `ops:read`（写操作需要 `ops:write`）。

| 方法 | 路径 | 说明 | 功能 |
|---|---|---|---|
| GET | `/ops/traces` | 按 `taskId` / `conversationId` / `messageId` / `traceId` 查询因果链：消息 → 路由决策 → Mailbox → Activation → 输出消息 | OPS-001 |
| GET | `/ops/mailbox` | Mailbox 监控：按成员会话的积压数、最早等待时长、租约状态 `?teamId=&minBacklog=` | OPS-002 |
| POST | `/ops/leases/{memberSessionId}:forceRelease` | 强制释放租约（先触发对账）`{ reason }`；需要 `ops:write` | OPS-002 |
| GET | `/ops/activations` | Activation 监控 `?status=&providerCode=&from=&to=`，含状态分布与 UNKNOWN 列表 | OPS-003 |
| GET | `/ops/route-decisions` | 路由决策查询 `?conversationId=&path=&ruleCode=` | OPS-007 |
| GET | `/ops/guard-events` | 防护拦截查询 `?teamId=&rule=` | OPS-008 |
| GET | `/ops/outbox` | Outbox 积压与最老未发布时间、各消费者滞后 | OPS-006 |
| GET | `/ops/dead-letters` | 死信列表（一期只读） | OPS-005 |

健康检查与指标走 Spring Actuator：`/actuator/health/liveness`、`/actuator/health/readiness`、`/actuator/prometheus`（仅集群内网访问）。

---

<a id="a17"></a>
## 17. WebSocket 帧协议

### 17.1 连接

1. 调用 `POST /api/v1/ws/ticket` 获取票据。
2. 连接 `wss://<host>/ws?ticket=<ticket>`，票据一次性、30 秒有效。
3. 连接成功后服务端发送 `AUTH_OK`。票据无效时发送 `AUTH_FAIL` 后关闭连接（关闭码 4001）。
4. 客户端每 25 秒发送 `PING`；服务端 60 秒未收到心跳则断开。
5. 断线后客户端按指数退避重连（1s、2s、4s … 最长 30s），重连后对每个打开的会话重新 `SUB`。

### 17.2 帧格式

```json
{ "t": "帧类型", "id": "帧 ID（客户端发起的请求帧需要，用于匹配响应）", "conv": "会话 ID（可选）", "data": { } }
```

### 17.3 客户端 → 服务端

| 帧 | data | 说明 |
|---|---|---|
| `PING` | `{}` | 心跳，服务端回 `PONG` |
| `SUB` | `{ "conversationId": "…", "lastSeq": 1020 }` | 订阅会话；`lastSeq` 可省略（新设备/首次打开时），省略时只回 `SUB_ACK`，客户端再用 HTTP 拉最新一页；传入 `lastSeq` 且小于服务端最新值时，服务端先发 `SYNC`（R13） |
| `UNSUB` | `{ "conversationId": "…" }` | 取消订阅 |
| `READ` | `{ "conversationId": "…", "seq": 1030 }` | 上报已读，服务端合并写入（1~2 秒节流），按 `LEAST(GREATEST(旧值, 上报值), lastSeq)` 推进游标，并向本人其他在线端推送 `UNREAD`（R9） |
| `TYPING` | `{ "conversationId": "…" }` | 正在输入（二期启用） |

发送消息走 HTTP 接口（第 7 章），一期 WebSocket 不提供发送帧。

### 17.4 服务端 → 客户端

| 帧 | data | 说明 |
|---|---|---|
| `AUTH_OK` | `{ "userId": "…", "serverTime": "…" }` | |
| `AUTH_FAIL` | `{ "code": "WS_4011", "message": "…" }` | |
| `PONG` | `{ "serverTime": "…" }` | |
| `SUB_ACK` | `{ "conversationId": "…", "lastSeq": 1030, "activeDrafts": [ { "draftId": "…", "activationId": "…", "sender": MemberBrief, "attempt": 1, "lastDeltaSeq": 12 } ], "readOnly": false }` | 订阅成功；`id` 与请求帧一致；`activeDrafts` 返回当前会话进行中的流式草稿供晚加入/重连客户端发现并按需拉取快照（R5）；已归档会话允许 `SUB` 并返回 `readOnly: true`（R14） |
| `SUB_FAIL` | `{ "conversationId": "…", "code": "IM_4031" }` | 无权限或会话不存在 |
| `SYNC` | `{ "conversationId": "…", "messages": [Message], "nextSeq": 1030, "hasMore": true, "truncated": false }` | 补齐；即使中间存在受众过滤或不可见消息，`nextSeq` 仍推进至已扫描位置；当 `lastSeq` 与服务端最新值差距超过 500 时，仅返回 `truncated: true`、`messages: []`、`hasMore: true`，由客户端改用 HTTP 分页拉取；普通补齐每次最多推 100 条，`hasMore` 为 true 时客户端改用 HTTP `afterSeq=nextSeq` 继续拉取（R13） |
| `PUSH` | `{ "event": "NEW", "message": Message }` | 新消息。客户端若发现 `seq <= localSeq` 则幂等丢弃；若 `seq > localSeq + 1`，用 HTTP `afterSeq=localSeq` 拉取并按响应 `nextSeq` 推进游标（允许受众过滤造成的合法空洞）。若收到携带 `draftId` 的 `AGENT_OUTPUT`，按 `draftId` 立即原子替换本地草稿并丢弃同 `draftId` 迟到流帧（R6）；与 `STREAM_END.message` 按 `message.id` 去重并共用同一套游标推进规则（R7） |
| `PUSH` | `{ "event": "RECALLED", "messageId": "…", "seq": 1024 }` | 消息撤回（实时加速帧；撤回同事务追加占新 `seq` 的 `SYSTEM`/`ASIDE` 墓碑消息 `MESSAGE_RECALLED`，确保断线补齐必达，R4） |
| `PUSH` | `{ "event": "EDITED", "message": Message }` | 消息编辑（预留，二期启用，R15） |
| `PUSH` | `{ "event": "CARD_UPDATED", "messageId": "…", "cardType": "TODO", "refId": "…" }` | 卡片对应的数据变了，客户端重新拉取 |
| `CONV_UPDATED` | `{ "conversationId": "…", "fields": ["name", "status", "responseMode", "agentsCanRead"] }` | 会话属性变更（取消归档、团队归档、任务归档时统一推送 `fields: ["status"]`，R14） |
| `UNREAD` | `{ "conversationId": "…", "unreadCount": 12, "unreadOverflow": false, "mentionUnreadCount": 1, "mentionUnreadOverflow": false }` | 未读数变化（推给未打开该会话的连接，以及处理 `READ` 后推给本人的其他在线端，R9） |
| `PRESENCE` | `{ "conversationId": "…", "items": [ { "memberId": "…", "status": "ONLINE\|AWAY\|OFFLINE" } ] }` | 真人在线状态变化 |
| `AGENT_STATUS` | `{ "conversationId": "…", "memberId": "…", "status": "IDLE\|QUEUED\|RUNNING\|WAITING_APPROVAL\|PAUSED", "activationId": "…", "detail": "正在调用工具：编辑 UserController.java" }` | Agent 执行状态 |
| `STREAM_START` | `{ "conversationId": "…", "draftId": "…", "attempt": 1, "activationId": "…", "sender": MemberBrief, "replyToMessageId": "…" }` | Agent 开始流式输出；`draftId` 每个 Activation 新生成一个，`attempt` 仅用于展示（R6） |
| `STREAM_DELTA` | `{ "draftId": "…", "activationId": "…", "attempt": 1, "deltaSeq": 12, "text": "分页参数" }` | 增量文本（新增 `activationId`，R5）；`deltaSeq` 在每个 `draftId` 内连续编号，计数器保存在 Redis `act:draft:{draftId}:seq`（R5）；客户端判断同 `draftId` 的旧帧时只看 `draftId`（若本地已收到同 `draftId` 正式消息或终结帧则直接丢弃，R6）；`deltaSeq` 跳号时调用 `GET /activations/{id}/stream-snapshot` 取完整快照 |
| `STREAM_TOOL` | `{ "draftId": "…", "activationId": "…", "attempt": 1, "toolCallId": "…", "title": "编辑 UserController.java", "kind": "edit", "status": "running\|completed\|failed" }` | 工具调用进度（新增 `activationId`，R5） |
| `STREAM_PLAN` | `{ "draftId": "…", "activationId": "…", "attempt": 1, "entries": [ { "content": "…", "status": "pending\|in_progress\|completed" } ] }` | Agent 的执行计划（新增 `activationId`，R5） |
| `STREAM_END` | `{ "draftId": "…", "activationId": "…", "attempt": 1, "posted": true, "message": Message \| null }` | 输出结束（新增 `activationId`、`posted`，`message` 允许为 `null`，R5/R6）；`posted=true` 时客户端用 `message` 原子替换草稿并与 `PUSH NEW` 按 `message.id` 去重、共用游标推进规则（R7）；`posted=false`（如 `autoPostOutput=false` 或无文本）时 `message=null`，客户端清理本地草稿 |
| `STREAM_ABORT` | `{ "draftId": "…", "activationId": "…", "attempt": 1, "reason": "CANCELLED\|FAILED\|INTERRUPTED\|YIELDED", "message": Message \| null }` | 中断（新增 `activationId`、`reason` 新增 `YIELDED`，R5/R6）；如果已有部分输出，`message` 为标记了 `interrupted=true` 的正式消息；Worker 宕机时由对账任务读取草稿快照、落一条 `interrupted=true` 正式消息并发 `STREAM_ABORT(reason=INTERRUPTED)`（R6） |
| `NOTIFY` | `{ "notification": { "id": "…", "type": "TODO_ASSIGNED", "title": "…", "refType": "TODO", "refId": "…", "link": "…" } }` | 站内通知 |
| `TODO_CHANGED` | `{ "todoId": "…", "status": "DECIDED" }` | 我的待办状态变化（多端同步） |
| `TASK_CHANGED` | `{ "taskId": "…", "rootId": "…", "fields": ["status", "assignee"], "version": 6 }` | 已打开的任务数据变化，客户端按需刷新 |
| `KICK` | `{ "scope": "CONVERSATION\|CONNECTION", "conversationId": "…", "reason": "REMOVED\|ARCHIVED\|REVOKED\|TOKEN_EXPIRED\|RESTART\|LOGOUT" }` | 强制取消订阅或断开。`RESTART` 时客户端应立即重连 |

`TASK_CHANGED` 只推送给当前正在查看该任务的连接：客户端打开任务页时发送 `SUB`，`conversationId` 填任务会话 ID 即可。

**流式草稿终止映射表（R6）**

| Activation 终态 / 场景 | 发送帧 | `posted` / `reason` | `message` |
|---|---|---|---|
| `SUCCEEDED` | `STREAM_END` | `posted=true`（`autoPostOutput=true` 且有文本）或 `posted=false` | 正式消息或 `null` |
| `YIELDED`（有文本） | `STREAM_END` | `posted=true`（或 `autoPostOutput=false` 时 `false`） | 正式消息或 `null` |
| `YIELDED`（无文本） | `STREAM_ABORT` | `reason="YIELDED"` | `null` |
| `FAILED` | `STREAM_ABORT` | `reason="FAILED"` | 有部分输出时为 `interrupted=true` 正式消息，否则 `null` |
| `CANCELLED` | `STREAM_ABORT` | `reason="CANCELLED"` | 有部分输出时为 `interrupted=true` 正式消息，否则 `null` |
| Worker 宕机（对账任务） | `STREAM_ABORT` | `reason="INTERRUPTED"` | 对账任务读草稿快照，有文本时落 `interrupted=true` 正式消息，否则 `null` |

> **去重与游标收敛（R7）**：`STREAM_END.message`（及非空的 `STREAM_ABORT.message`）与 `PUSH{event:"NEW"}` 携带同一正式消息时，客户端按 `message.id` 去重，并共用同一套本地 `seq` 游标推进规则。

---

<a id="a18"></a>
## 18. Worker gRPC 接口

### 18.1 约定

| 项 | 约定 |
|---|---|
| 地址 | Java `api` 角色实例的 gRPC 端口（集群内网），如 `teams-api:9090` |
| 认证 | mTLS，或每次调用携带元数据 `authorization: Bearer <service-jwt>` |
| 追踪 | 元数据携带 `traceparent` |
| 错误 | 标准 gRPC 状态码；业务错误在 `google.rpc.ErrorInfo` 中给出 `reason`（即第 20 章错误码） |
| fencing | `RenewLease`、`ReleaseLease`、`AckBatch`、`GetActivationContext`、`IssueMcpCredential`、`Report`、`StreamProgress`、`CompleteTurn`、`RequestPermission`、`GetPermissionDecision` 都必须带领取时得到的 `fencing_token`；统一校验条件为 `mb_lease.activation_id = req.activation_id AND fencing_token = req.fencing_token AND holder_worker_id IS NOT NULL`（`RenewLease` 额外要求 `expires_at >= now()`），不满足返回 `FAILED_PRECONDITION`，reason `MB_4091`；`AckBatch`、`ReleaseLease` 与对账接管时均将 `fencing_token` 加 1 并清空持有者（R18） |

### 18.2 接口定义（权威源文件：`contracts/proto/cimi/teams/worker/v1/worker.proto`）

```protobuf
syntax = "proto3";
package cimi.teams.worker.v1;

import "google/protobuf/timestamp.proto";
import "google/protobuf/struct.proto";

// ============ Mailbox：领取与确认 ============
service MailboxService {
  // 领取某个成员会话的一批待办。成员会话已有有效租约时返回 ALREADY_EXISTS；
  // 团队并发达到上限时返回 RESOURCE_EXHAUSTED（reason MB_4291）；无待办时不占租约、不递增 token（R16）。
  rpc ClaimBatch(ClaimBatchRequest) returns (ClaimBatchResponse);
  rpc RenewLease(RenewLeaseRequest) returns (RenewLeaseResponse);
  // 主动释放租约：未处理的待办退回 READY
  rpc ReleaseLease(ReleaseLeaseRequest) returns (ReleaseLeaseResponse);
  // 逐条确认待办处理结果，并释放租约
  rpc AckBatch(AckBatchRequest) returns (AckBatchResponse);
}

message ClaimBatchRequest {
  string member_session_id = 1;
  string worker_id = 2;
  int32 max_items = 3;                 // 默认 20
}
message ClaimBatchResponse {
  string activation_id = 1;            // Java 生成
  string request_id = 2;               // 稳定请求 ID，用于链路追踪（对账改由 ReportAlive 判定，R20）
  int64 fencing_token = 3;
  google.protobuf.Timestamp lease_expires_at = 4;
  repeated MailboxItem items = 5;      // 已按聚合规则组成一批，可能为空（无待办时）
  MemberSessionInfo session = 6;
  string draft_id = 7;                 // 本次执行的流式草稿 ID，供 StreamProgress 与 CompleteTurn 关联
  int32 attempt = 8;                   // 尝试序号（从 1 递增）
}
message MailboxItem {
  string item_id = 1;
  string trigger_type = 2;             // MESSAGE_MENTION / LEADER_DEFAULT / TASK_ASSIGNED / …
  string trigger_ref_type = 3;         // MESSAGE / TASK / TODO
  string trigger_ref_id = 4;
  string task_id = 5;
  int32 priority = 6;
  int32 chain_depth = 7;
}
message MemberSessionInfo {
  string member_session_id = 1;
  string team_session_id = 2;
  string team_member_id = 3;
  string member_display_name = 4;
  string provider_code = 5;            // OPENCODE_ACP / CIMI_HARNESS
  string provider_session_id = 6;      // 为空表示需要新建会话
  AgentRuntimeConfig agent_config = 7;
  string workspace_root_path = 8;      // Task Workspace 在共享文件系统中的路径
  repeated PathGrant path_grants = 9;  // 用于设置挂载与目录权限
}
message AgentRuntimeConfig {
  string agent_definition_id = 1;
  int32 version_no = 2;
  string model = 3;
  string instructions = 4;
  google.protobuf.Struct tool_policy = 5;
  google.protobuf.Struct extra_mcp_servers = 6;
  google.protobuf.Struct limits = 7;
  bool auto_post_output = 8;
}
message PathGrant { string path_prefix = 1; string access = 2; }  // RO / RW

message RenewLeaseRequest { string member_session_id = 1; string activation_id = 2; int64 fencing_token = 3; }
message RenewLeaseResponse { google.protobuf.Timestamp lease_expires_at = 1; }
message ReleaseLeaseRequest { string member_session_id = 1; string activation_id = 2; int64 fencing_token = 3; string reason = 4; }
message ReleaseLeaseResponse {}

message AckBatchRequest {
  string activation_id = 1;
  int64 fencing_token = 2;
  repeated ItemAck acks = 3;
}
message ItemAck {
  string item_id = 1;
  string result = 2;                   // DONE / SKIPPED / FAILED_RETRYABLE / FAILED
  string note = 3;
}
message AckBatchResponse {
  bool has_more_ready = 1;             // 该成员会话还有 READY 待办，Worker 可立即再次领取
}

// ============ 结构化上下文与执行身份 ============
service ContextService {
  // 返回已按权限过滤的结构化协作事实包；Worker 侧按 L0-L3 Cache-Safe 分层渲染 Prompt
  rpc GetActivationContext(GetActivationContextRequest) returns (ActivationContext);
}
message GetActivationContextRequest {
  string activation_id = 1;
  int64 fencing_token = 2;
  bool force_bootstrap = 3;            // true：Worker 主动重建会话时要求返回完整 L1 引导事实
}
message ActivationContext {
  bool bootstrap = 1;                  // true：新会话或重建会话的首次 Turn（注入 L1 冻结态）
  TeamCollabSpec collab_spec = 2;      // L1：团队协作说明、响应模式与自治策略摘要
  MemberRoleInfo member_role = 3;      // L1：当前成员角色、职责与团队成员名录
  TaskContextSnapshot task = 4;        // L1/L3：当前任务目标、验收标准、状态与依赖摘要
  repeated DecisionEntry active_decisions = 5; // L3：活跃活共识黑板（human_verified 优先）
  repeated DeltaMessage delta_messages = 6;    // L3：自 consumed_seq 后的增量可见消息（已跳过不可读区间）
  repeated ArtifactRef authorized_artifacts = 7; // L1/L3：已授权的产物与文件引用
  repeated TriggerItem triggers = 8;   // L3：触发本次唤醒的待办与事件摘要
  ConversationSummarySnapshot latest_summary = 9; // L3：最近分段摘要（重建或长历史时提供）
  int64 consumed_seq_after = 10;       // 本次注入后的消费游标，CompleteTurn 时回传
  int64 decisions_version = 11;        // 决策黑板版本摘要（用于检测漂移）
  bool previous_turn_interrupted = 12; // true：上一轮因宕机或取消中断，提醒 Worker 提示 Agent 核对 Workspace
}
message TeamCollabSpec {
  string team_id = 1;
  string team_name = 2;
  string conversation_id = 3;
  string response_mode = 4;            // LEADER_MANAGED / MENTION_ONLY / HUMAN_DISCUSSION
  string instructions_markdown = 5;    // 协作定义中的自然语言规范
  repeated string available_mcp_tools = 6; // 本次授权裁剪后的可用 MCP 工具名列表
}
message MemberRoleInfo {
  string member_id = 1;
  string display_name = 2;
  bool is_leader = 3;
  string responsibility = 4;
  repeated TeamMemberBrief teammates = 5;
}
message TeamMemberBrief {
  string member_id = 1;
  string display_name = 2;
  string member_type = 3;              // HUMAN / AGENT
  bool is_leader = 4;
  string responsibility = 5;
}
message TaskContextSnapshot {
  string task_id = 1;
  string root_task_id = 2;
  string title = 3;
  string description = 4;
  string completion_criteria = 5;
  string status = 6;
  string priority = 7;
  string acceptance_mode = 8;
  repeated string upstream_task_summaries = 9;
  repeated string open_todo_summaries = 10;
}
message DecisionEntry {
  string decision_id = 1;
  string kind = 2;                     // GOAL / DECISION / CONSTRAINT / OPEN_CONFLICT
  string title = 3;
  string content = 4;
  bool human_verified = 5;
  google.protobuf.Timestamp updated_at = 6;
}
message DeltaMessage {
  string message_id = 1;
  int64 seq = 2;
  string sender_member_id = 3;
  string sender_name = 4;
  string sender_type = 5;              // HUMAN / AGENT / SYSTEM
  string interaction_mode = 6;         // NORMAL / ASIDE / FAST_ASK
  string text = 7;
  repeated string mentioned_member_ids = 8;
  string reply_to_message_id = 9;
  google.protobuf.Timestamp created_at = 10;
}
message ArtifactRef {
  string artifact_id = 1;
  string name = 2;
  string version_id = 3;
  int32 version_no = 4;
  string source_path = 5;
  string uri = 6;
  string note = 7;
}
message TriggerItem {
  string item_id = 1;
  string trigger_type = 2;
  string ref_type = 3;
  string ref_id = 4;
  string task_id = 5;
  string summary = 6;
}
message ConversationSummarySnapshot {
  int64 covered_to_seq = 1;
  string summary_text = 2;
}

service ExecutionContextService {
  // 签发或轮换成员会话级 MCP 凭证。新进程或持有者变化时调用，凭证随 session/new 注入 Teams MCP（R24）
  rpc IssueMcpCredential(IssueMcpCredentialRequest) returns (IssueMcpCredentialResponse);
}
message IssueMcpCredentialRequest { string member_session_id = 1; string activation_id = 2; int64 fencing_token = 3; }
message IssueMcpCredentialResponse {
  string mcp_url = 1;                  // Teams MCP Server 地址（Streamable HTTP）
  string credential = 2;               // 放入 Authorization 请求头；旧凭证同时作废
}

// ============ Activation：上报、流式、完成 ============
service ActivationService {
  rpc Report(ReportRequest) returns (ReportResponse);
  // 客户端流：流式事件。Java 按 50~100ms 合并后扇出到 IM 临时通道
  rpc StreamProgress(stream ProgressEvent) returns (StreamProgressResponse);
  // Turn 结束：提交最终输出、分离的活跃/等待耗时与用量，Java 通过 mb_activation 非终态 CAS 保证幂等，写入正式消息、记账、更新消费游标（R7）
  rpc CompleteTurn(CompleteTurnRequest) returns (CompleteTurnResponse);
}
message ReportRequest {
  string activation_id = 1;
  int64 fencing_token = 2;
  int32 status_seq = 3;                // 单调递增，乱序的旧上报被忽略
  string status = 4;                   // SUBMITTED / RUNNING / UNKNOWN
  string provider_session_id = 5;      // 新建会话后回填
  google.protobuf.Timestamp at = 6;
}
message ReportResponse {}

message ProgressEvent {
  string activation_id = 1;
  int64 fencing_token = 2;
  int64 seq = 3;                       // 事件序号，从 1 递增
  string draft_id = 4;                 // 对应 ClaimBatchResponse.draft_id
  int32 attempt = 5;                   // 对应 ClaimBatchResponse.attempt
  oneof event {
    TextDelta text_delta = 10;
    TextDelta thought_delta = 11;      // 不推给普通成员，只进入执行详情
    ToolCall tool_start = 12;
    ToolCall tool_update = 13;
    Plan plan = 14;
  }
}
message TextDelta { string text = 1; }
message ToolCall { string tool_call_id = 1; string title = 2; string kind = 3; string status = 4; string summary = 5; }
message Plan { repeated PlanEntry entries = 1; }
message PlanEntry { string content = 1; string status = 2; string priority = 3; }
message StreamProgressResponse { int64 last_accepted_seq = 1; }

message CompleteTurnRequest {
  string activation_id = 1;
  int64 fencing_token = 2;
  string outcome = 3;                  // SUCCEEDED / FAILED / CANCELLED / YIELDED
  string stop_reason = 4;              // end_turn / cancelled / max_tokens / max_turn_requests / refusal
  string final_text = 5;               // 累积的最终输出（Markdown）
  bool retryable = 6;
  string error_code = 7;
  string error_message = 8;
  Usage usage = 9;
  int64 consumed_seq = 10;             // 来自 ActivationContext.consumed_seq_after；仅在 outcome 为 SUCCEEDED 或 YIELDED 时推进（R19）
  google.protobuf.Timestamp ended_at = 11;
  string draft_id = 12;                // 回填正式消息，供前端原子去重收敛
  int32 attempt = 13;
  string yield_kind = 14;              // NONE / YIELD_CHECKPOINT / YIELD_SUSPEND / YIELD_WAIT_EVENT
}
message Usage {
  int64 input_tokens = 1;
  int64 output_tokens = 2;
  int64 duration_ms = 3;               // 总耗时（active_exec_ms + wait_duration_ms）
  string model = 4;
  int64 active_exec_ms = 5;            // 不含人工/事件等待的活跃执行时长
  int64 wait_duration_ms = 6;          // 等待工具审批/事件/外部依赖的墙钟时长
  int64 cached_tokens = 7;             // Prompt Cache 命中 Token 数（可选）
}
message CompleteTurnResponse { string final_message_id = 1; int64 final_message_seq = 2; }

// ============ 工具权限决策（异步非阻塞票据模型） ============
service PermissionService {
  // 非阻塞：策略命中立即返回 DECIDED；需人工审批时生成待办并立即返回 PENDING + todo_id，
  // 人工决出或超时后由 Java 经 ControlService.WatchControls 推送 PERMISSION_DECIDED。
  rpc RequestPermission(RequestPermissionRequest) returns (RequestPermissionResponse);
  // 控制流断连重连及等待期间的幂等补查接口：Worker 等待期间每 15 秒轮询一次，到达 expires_at 时再补查一次（R17）
  rpc GetPermissionDecision(GetPermissionDecisionRequest) returns (GetPermissionDecisionResponse);
}
message RequestPermissionRequest {
  string activation_id = 1;
  int64 fencing_token = 2;
  string tool_call_id = 3;
  string tool_kind = 4;
  string title = 5;
  string args_digest = 6;              // Worker 侧先做脱敏与截断
  repeated string offered_options = 7; // ALLOW_ONCE / ALLOW_ALWAYS / REJECT_ONCE / REJECT_ALWAYS
  string rule_pattern_hint = 8;        // 可选，ALLOW_ALWAYS/REJECT_ALWAYS 写入会话规则时的匹配模式提示（R21）
}
message RequestPermissionResponse {
  string status = 1;                   // DECIDED / PENDING
  string decision = 2;                 // status=DECIDED 时有值，从 offered_options 中选一个
  string source = 3;                   // PLATFORM_DENY / AGENT_POLICY / SESSION_RULE / HUMAN / TIMEOUT / VOIDED（R21）
  string todo_id = 4;                  // status=PENDING 时返回真人待办 ID
  google.protobuf.Timestamp expires_at = 5; // status=PENDING 时返回超时截止时间
}
message GetPermissionDecisionRequest {
  string activation_id = 1;
  int64 fencing_token = 2;
  string todo_id = 3;
}
message GetPermissionDecisionResponse {
  string status = 1;                   // PENDING / DECIDED
  string decision = 2;
  string source = 3;                   // PLATFORM_DENY / AGENT_POLICY / SESSION_RULE / HUMAN / TIMEOUT / VOIDED（R21）
}

// ============ 控制命令 ============
service ControlService {
  // 服务端流：Worker 启动后订阅，Java 下发取消、暂停、权限决策结果等命令；
  // 跨实例通过 Redis 频道 ctl:worker:{workerId} 路由到持有流的实例；取消由 ReportAlive 兜底，撤权靠凭证校验当场生效（R17）
  rpc WatchControls(WatchControlsRequest) returns (stream ControlCommand);
  rpc AckControl(AckControlRequest) returns (AckControlResponse);
}
message WatchControlsRequest { string worker_id = 1; }
message ControlCommand {
  string command_id = 1;
  string type = 2;                     // CANCEL_ACTIVATION / CLOSE_MEMBER_SESSION / REVOKE_CREDENTIAL / PERMISSION_DECIDED
  string activation_id = 3;
  string member_session_id = 4;
  string reason = 5;
  PermissionDecisionPayload permission_decision = 6; // type=PERMISSION_DECIDED 时填充
}
message PermissionDecisionPayload {
  string todo_id = 1;
  string tool_call_id = 2;
  string decision = 3;                 // ALLOW_ONCE / ALLOW_ALWAYS / REJECT_ONCE / REJECT_ALWAYS
  string source = 4;                   // HUMAN / TIMEOUT
}
message AckControlRequest { string command_id = 1; string result = 2; string note = 3; }
message AckControlResponse {}

// ============ 对账 ============
service ReconcileService {
  // Worker 启动及运行期间按 worker.alive.interval_seconds（默认 10s）周期上报仍在运行的 Activation，
  // Java 据此对账 UNKNOWN 与过期租约：租约过期但 Worker 仍在跑的放入 activation_ids_to_abort；
  // Worker 失联或未上报的标为 FAILED+retryable、token 加 1、退回 READY 并按 R6 发 STREAM_ABORT（R20）
  rpc ReportAlive(ReportAliveRequest) returns (ReportAliveResponse);
}
message ReportAliveRequest { string worker_id = 1; repeated string running_activation_ids = 2; }
message ReportAliveResponse { repeated string activation_ids_to_abort = 1; }
```

### 18.3 唤醒通知（Kafka）

Worker 订阅 topic `teams.mailbox`（分区键 memberSessionId）。消息体为事件信封（[表结构附录 18.9](phase1-db-schema.md#d18)），`type = mailbox.ready`：

```json
{ "eventId": "…", "type": "mailbox.ready", "schemaVersion": 1, "occurredAt": "…",
  "aggregateType": "MEMBER_SESSION", "aggregateId": "<memberSessionId>",
  "data": { "memberSessionId": "…", "teamId": "…", "providerCode": "OPENCODE_ACP", "readyCount": 2, "topPriority": 5 } }
```

该通知只表示「有待办可领」，Worker 收到后调用 `ClaimBatch`；重复通知无副作用。周期任务 `mailbox-wake-scan` 会兜底为 `status=READY AND available_at<=now()` 且无有效租约的成员会话补发 `mailbox.ready`（R16）。

### 18.4 调用时序

```text
Kafka mailbox.ready
 → ClaimBatch                              得到 activation_id、fencing_token、draft_id、attempt、待办、会话信息
 → (新进程或持有者变化时) IssueMcpCredential 得到 MCP 地址与凭证 → ACP session/new（R24）
 → GetActivationContext                    得到结构化授权事实包 → Worker 按 L0–L3 Cache-Safe 渲染 Prompt
 → Report(SUBMITTED / RUNNING)             → ACP session/prompt
 → StreamProgress(…)                       ACP session/update 持续转发（带 draft_id、attempt）
 → (需要时) PermissionService.RequestPermission
      ├─ 策略命中 → 立即返回 DECIDED
      └─ 需人工审批 → 立即返回 PENDING(todo_id) → 等待 ControlService 推送 PERMISSION_DECIDED（跨实例经 Redis ctl:worker:{workerId} 路由；等待期间每 15 秒及到期时调 GetPermissionDecision 轮询兜底，R17）
 → CompleteTurn                            上报最终输出、active_exec_ms / wait_duration_ms、draft_id → 落正式消息
 → AckBatch                                has_more_ready=true 时再次 ClaimBatch
 期间按 TTL/2 周期 RenewLease，并按 worker.alive.interval_seconds（默认 10s）周期 ReportAlive（R20）
```

---

<a id="a19"></a>
## 19. Agent MCP Tools

### 19.1 约定

| 项 | 约定 |
|---|---|
| 传输 | MCP Streamable HTTP，地址由 `IssueMcpCredential` 返回 |
| 认证 | 请求头 `Authorization: Bearer <成员会话凭证>` |
| 调用前提 | 凭证有效、**该成员会话当前有进行中的 Activation，且 `mb_lease.holder_worker_id = credential_worker_id`**（`ClaimBatch` 发现持有者变化时作废旧凭证）；否则返回错误 `MCP_4031`（R24） |
| 身份 | 调用者身份固定为该 Agent 成员，参数中不接受「代表其他成员」 |
| 工具列表 | 按成员权限与协作策略动态裁剪；无权限的工具不出现在 `tools/list` 中 |
| 返回 | 成功返回 JSON 文本内容；业务失败返回 `isError: true`，内容为 `{ "code": "…", "message": "…" }`，便于 Agent 理解并调整 |
| 默认作用域 | 未指定 `conversationId` / `taskId` 时，默认为触发本次 Activation 的会话和任务 |

### 19.2 工具清单

| Tool | 输入 | 输出 | 对应功能 |
|---|---|---|---|
| `post_message` | `{ conversationId?, markdown, mentions?: [memberId 或 "LEADER"], replyToMessageId?, clientMsgId? }`（可选 `clientMsgId`；未传时服务端按 `turn:{activationId}:{conversationId}:{内容哈希}` 去重；去重命中但会话不同时返回 409 `COMMON_4092`，R3） | `{ messageId, seq }` | AG-020 |
| `read_messages` | `{ conversationId?, afterSeq?, beforeSeq?, limit? (≤100) }` | `{ messages: [{messageId, seq, sender, text, mentions, createdAt}], nextSeq, hasMore }`（R3） | AG-021 |
| `list_members` | `{ }` | `{ members: [{memberId, displayName, type, isLeader, responsibility, status}] }` | 支撑 @ 与分配 |
| `get_task` | `{ taskId? }` | Task + `dependencies` + `artifacts` + `openTodos` | AG-022 |
| `list_tasks` | `{ rootId?, status?, assigneeMemberId?, mine?: bool }` | `{ tasks: [Task 精简] }` | AG-022 |
| `create_subtask` | `{ parentTaskId?, title, description?, assigneeMemberId?, acceptanceMode?, priority?, dueAt?, dependsOn?: [taskId] }` | `{ taskId }` | AG-023 |
| `update_task` | `{ taskId, title?, description?, completionCriteria?, priority?, dueAt?, expectedVersion }` | `{ taskId, version }` | AG-023 |
| `assign_task` | `{ taskId, assigneeMemberId, expectedVersion }` | `{ taskId, version }` | AG-024 |
| `claim_task` | `{ taskId, expectedVersion }` | `{ taskId, version }` | AG-024 |
| `add_dependency` | `{ taskId, upstreamTaskId }` | `{ dependencyId }` | AG-025 |
| `start_task` | `{ taskId, expectedVersion }` | `{ taskId, status, version }` | TK-040 |
| `report_blocked` | `{ taskId, reason, expectedVersion }` | `{ taskId, status, version }` | AG-033 |
| `publish_artifact` | `{ taskId?, sourcePath, artifactName, artifactId?, note?, visibility? }`（服务端按 activationId + sourcePath + 文件哈希做幂等） | `{ artifactId, versionId, versionNo }` | AG-027 |
| `submit_for_acceptance` | `{ taskId, artifactVersionIds: [], note?, expectedVersion }` | `{ acceptanceRecordId, status, todoId? }` | AG-026 |
| `request_approval` | `{ taskId?, title, action, scope, reason, assigneeMemberId? (默认业务负责人) }` | `{ todoId }`；结果以 `APPROVAL_RESULT` 待办重新唤醒 Agent | AG-028 |
| `ask_human` | `{ taskId?, question, options?: [], assigneeMemberId? }` | `{ todoId }`；答复以 `HUMAN_ANSWER` 待办重新唤醒 Agent | AG-028 |
| `record_decision` | `{ taskId?, kind?, title, content, reason?, evidence?, sourceMessageIds? }`（`kind` 默认 `DECISION`，与已锁定 `humanVerified=true` 条目冲突时应写 `OPEN_CONFLICT`） | `{ decisionId }` | AG-029 |
| `acquire_file_lock` | `{ path, ttlSeconds? (默认 300，最大 1800) }` | `{ lockId, fencingToken, expiresAt }`；已被他人持有时返回错误并附持有者 | AG-030 |
| `release_file_lock` | `{ lockId }` | `{ released: true }` | AG-030 |
| `get_shared_context` | `{ taskId? }` | `{ goal, completionCriteria, decisions, artifacts, latestSummary, recentTaskChanges }` | AG-031 |

> 一期不开放 `subscribe_event`、`register_hook`（二期）。Agent 的最终回答默认由 `CompleteTurn` 自动写成正式消息；只有需要在 Turn 中途发言或 @ 他人时才调用 `post_message`。

---

<a id="a20"></a>
## 20. 错误码

格式：`模块_HTTP状态码+序号`。

| 错误码 | HTTP | 说明 |
|---|---|---|
| `COMMON_4000` | 400 | 参数校验失败，`details.fieldErrors` 给出字段错误 |
| `COMMON_4010` | 401 | 未登录或令牌过期 |
| `COMMON_4030` | 403 | 无权限 |
| `COMMON_4040` | 404 | 资源不存在 |
| `COMMON_4090` | 409 | 版本冲突，`details.currentVersion` |
| `COMMON_4092` | 409 | 幂等键已被不同请求使用（含 `clientMsgId` 跨会话命中，R3） |
| `COMMON_4290` | 429 | 请求过于频繁 |
| `COMMON_5000` | 500 | 服务内部错误 |
| `COMMON_5030` | 503 | 依赖服务不可用（文件管理、AI 网关等） |
| `AUTH_4011` | 401 | SSO 授权码无效 |
| `AUTH_4012` | 401 | 刷新令牌无效或已吊销 |
| `AUTH_4031` | 403 | 用户已停用 |
| `PRJ_4221` | 422 | 项目下仍有启用中的团队，不能归档 |
| `PRJ_4222` | 422 | 用户不是项目成员，不能加入团队 |
| `TEAM_4221` | 422 | 团队配置校验未通过 |
| `TEAM_4222` | 422 | 团队不是 ENABLED 状态，不能创建任务 |
| `TEAM_4223` | 422 | 团队运行过任务，不能删除 |
| `TEAM_4224` | 422 | 团队有进行中的任务，不能归档 |
| `TEAM_4225` | 422 | Agent 定义已停用 |
| `TEAM_4091` | 409 | 成员显示名重复 / 用户已在团队中 |
| `IM_4031` | 403 | 不是会话成员 |
| `IM_4032` | 403 | 会话已归档，不能发言 |
| `IM_4221` | 422 | 超过撤回时间窗口 |
| `IM_4222` | 422 | 消息内容超长或为空 |
| `IM_4223` | 422 | mention 的成员不在会话中 |
| `TASK_4220` | 422 | 当前状态不允许该操作，`details.status`、`details.allowedActions` |
| `TASK_4221` | 422 | 依赖会形成环，`details.cycle` 给出环路 |
| `TASK_4222` | 422 | 前置依赖未完成，不能开始 |
| `TASK_4223` | 422 | 任务已开始或存在下游依赖，不能删除 |
| `TASK_4224` | 422 | 提交成果时未绑定产物版本（MANUAL 模式） |
| `TASK_4225` | 422 | 协作策略不允许该操作 |
| `TASK_4091` | 409 | 任务已被其他成员认领 |
| `DEC_4221` | 422 | 决策/共识条目已被真人确认锁定（`humanVerified=true`），Agent 禁止覆写 |
| `TODO_4091` | 409 | 待办已被处理，`details.decision` |
| `TODO_4221` | 422 | 待办已作废或已过期（含关联 Activation 终态自动作废，R21） |
| `TODO_4222` | 422 | 决定取值与待办类型不匹配 |
| `FILE_4221` | 422 | 文件超过大小限制 |
| `FILE_4222` | 422 | 上传校验失败（大小或哈希不一致） |
| `WSP_4231` | 423 | 文件被他人锁定，`details.lock` |
| `WSP_4031` | 403 | 对该路径没有写权限 |
| `ART_4221` | 422 | 源文件不存在或不在 Workspace 内 |
| `MB_4091` | 409 | fencing token 过期（租约已失效） |
| `MB_4092` | 409 | 成员会话已有有效租约 |
| `MB_4221` | 422 | 成员或成员会话已暂停 / 隔离 |
| `MB_4291` | 429 | 团队并发执行数达到上限（gRPC `RESOURCE_EXHAUSTED`，R16） |
| `MCP_4031` | 403 | MCP 凭证无效、持有者不匹配，或当前没有进行中的 Activation（R24） |
| `GUARD_4291` | 429 | 触发防护规则（链深度、往返、轮次上限），`details.rule` |
| `WS_4011` | — | WebSocket 票据无效（WS 帧中使用） |

---

## 附：评审时请重点确认

| 编号 | 事项 | 当前设计 |
|---|---|---|
| I1 | 一期 WebSocket 不提供发送帧，统一走 HTTP 发送 | 便于幂等与错误处理；如需更低延迟，二期增加 `SEND` 帧 |
| I2 | `PermissionService` 异步化改造 | **已采用异步票据模型**：`RequestPermission` 立即返回 `DECIDED`/`PENDING`，结果经 `ControlService` 推送（断连可调用 `GetPermissionDecision` 补查），避免 600 秒长连接阻塞与滚动发布误杀 |
| I3 | 工作台、看板使用聚合接口 | 减少前端请求次数；接口字段以前端设计稿为准再微调 |
| I4 | 新建项目需要平台权限点 `project:create` | 默认只授予 `ADMIN`；如果希望所有人都能建项目，改为登录用户即可 |

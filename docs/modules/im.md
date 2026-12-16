# IM 模块技术文档（`com.cimi.teams.im`）

> 对应架构设计：`docs/architecture/java/phase1-db-schema.md §8`、`docs/architecture/java/phase1-api.md §6 / §7 / §17`、`docs/architecture/java/backend-java-features.md`（IM-001 ~ 005、007、008、010、011、015、020 ~ 028、030、032、035、040、042、043、044）。

---

## 1. 功能总览与六边形分层

IM 模块负责团队群组（`TEAM_CHANNEL`）与任务会话（`TASK_THREAD`）的全生命周期管理、会话内严格单调递增序号（`seq`）分配、消息幂等去重、结构化 `@` 提及、撤回墓碑、99 未读规则与已读游标推进、Agent 流式草稿状态管理以及原生 Spring WebSocket 实时网关（`/ws`）。

```text
com.cimi.teams.im
├── domain/          纯 Java 领域层（严禁 Spring / MyBatis-Plus / Kafka 导入）
│   ├── ConversationType / ConversationStatus / ResponseMode / HistoryVisibility / ConversationMemberStatus
│   ├── MessageType / InteractionMode / SenderType / MessageStatus / CausationType
│   ├── MentionTargetType / MessageTaskLinkType / StreamFrameType / StreamAbortReason / ActivationTerminalState
│   ├── UnreadCount / UnreadCalculator（99 上限与 R9 游标钳位/推进）
│   ├── StreamTerminationResult / StreamTerminationMapper（R6 终止映射表）
│   └── ImDomainRules（长度校验、撤回窗口、SYNC 500 截断阈值、分页上限）
├── api/             对外公开契约（@NamedInterface("api")）
│   ├── ImFacade
│   ├── DTOs：ConversationDto / ConversationMemberDto / MessageDto / MessageMentionDto / MessagePageDto /
│   │         MessageTaskLinkDto / ActiveDraftDto / StreamSnapshotDto / UnreadSummaryDto
│   ├── Commands：CreateTeamChannelCommand / CreateTaskThreadCommand / SendMessageCommand /
│   │             SendSystemOrCardCommand / LinkMessageToTaskCommand / StreamFrameCommand / MentionInput
│   └── Events：MessageCreatedEvent / MessageRecalledEvent
├── infrastructure/  数据持久化与出站适配器
│   ├── 7 张表 Entity（继承 BaseEntity）+ @Mapper 接口（ConversationMapper 提供原子递增 last_seq）
│   ├── StreamDraftStore / RedisStreamDraftStore（Redis 键 act:draft:{draftId}:seq 与草稿快照）
│   └── WsSessionPushPort（应用层向 GATEWAY 角色推送实时帧的出站端口）
├── application/     应用服务与事务边界
│   ├── ImConversationService（会话管理、成员 R14 重入重置、R9 已读钳位与 99 未读汇总）
│   ├── ImMessageService（R3 幂等去重、R10 agent_readable 快照、R8 mention.seq、R4 撤回墓碑、R2 nextSeq）
│   ├── ImStreamService（流式草稿帧推送、R5/R6 终止映射与快照查询）
│   ├── ImFacadeImpl（ImFacade 门面实现）
│   └── ImDomainEventListener（监听 TeamCreated / TeamArchived / TeamMemberRemoved / UserDisabled）
└── adapter/         入站适配器（按 TeamsRole 角色装配）
    ├── ConversationController（@ConditionalOnTeamsRole(TeamsRole.API)）
    ├── MessageController（@ConditionalOnTeamsRole(TeamsRole.API)）
    ├── ImWebSocketConfig（@ConditionalOnTeamsRole(TeamsRole.GATEWAY)，注册 /ws）
    └── ImWebSocketHandler（@ConditionalOnTeamsRole(TeamsRole.GATEWAY)，实现 WsSessionPushPort）
```

---

## 2. 数据库表结构（`V8__im_tables.sql`）

迁移脚本位于 `cimiteam-controller/teams-app/src/main/resources/db/migration/V8__im_tables.sql`，全部 7 张表均包含 6 个公共字段（`id`、`is_delete`、`create_by`、`create_time`、`update_by`、`update_time`）。

| 表名 | 核心职责 | 关键字段与约束 / 索引 |
|---|---|---|
| `im_conversation` | 会话主表 | `last_seq` 由行锁 `UPDATE ... SET last_seq = last_seq + 1 RETURNING last_seq` 原子分配；`version` 仅控管理字段乐观锁；`idx_im_conv_team_status (team_id, status)`、`uk_conv_team_default (team_id) WHERE is_default = true` |
| `im_conversation_member` | 会话成员 | `joined_seq`（R11/R14）；`uk_im_conv_member (conversation_id, team_member_id)`、`idx_im_conv_member_user_status (user_id, status)` |
| `im_message` | 消息主表 | `agent_readable`（R10 写入快照）、`interaction_mode`（`NORMAL`/`ASIDE`/`FAST_ASK`）、`sender_type`（含 `ASSISTANT` R28）、`causation_type`（含 `FAST_PATH` R28）、`draft_id`/`attempt`/`interrupted`（R6）；`uk_msg_conv_seq (conversation_id, seq)`、`idx_msg_activation`、`idx_msg_text_trgm`（GIN） |
| `im_message_send_dedup` | 发送幂等 | `uk_msg_send_dedup (sender_member_id, client_msg_id)`；同会话重发返回原消息，跨会话碰撞抛 409 `COMMON_4092`（R3） |
| `im_message_mention` | 结构化 @ 提及 | 含冗余 `seq bigint not null`（R8）；`idx_mention_target_user (target_user_id, create_time desc)`、`idx_mention_message`、`idx_mention_conv_target_seq (conversation_id, target_member_id, seq)`（R8） |
| `im_read_cursor` | 成员已读游标 | `uk_im_read_cursor (conversation_id, team_member_id)`；配合 `UnreadCalculator` 落实 R9 推进与钳位规则 |
| `im_message_task_link` | 消息与任务关联 | `link_type` 支持 `SOURCE` / `RELATED` / `CARD`（R12）；`uk_msg_task (message_id, task_id)`、`idx_msg_task_link_task (task_id)` |

---

## 3. REST 接口说明（`@ConditionalOnTeamsRole(TeamsRole.API)`）

### 3.1 会话接口（`ConversationController`，`phase1-api.md §6`）

| 方法 | 路径 | 说明 |
|---|---|---|
| `GET` | `/api/v1/conversations` | 我的会话列表（`?teamId=&type=&status=`），按 `lastMessageAt` 倒序，含 99 规则未读数 |
| `GET` | `/api/v1/conversations/unread-summary` | 全局未读汇总 `{ totalUnread, totalOverflow, mentionUnread, mentionOverflow }` |
| `GET` | `/api/v1/conversations/{id}` | 会话详情（校验会话成员权限 `IM_4031`） |
| `POST` | `/api/v1/teams/{teamId}/conversations` | 在团队下新建主题群组 |
| `PATCH` | `/api/v1/conversations/{id}` | 重命名 / 修改描述（校验 `expectedVersion`，冲突返回 `COMMON_4090`） |
| `PATCH` | `/api/v1/conversations/{id}/response-mode` | 切换 `responseMode` 与 `agentsCanRead`，广播 `CONV_UPDATED` |
| `POST` | `/api/v1/conversations/{id}:archive` | 归档只读；推 `KICK(reason=ARCHIVED)` 与 `CONV_UPDATED{fields:["status"]}`（R14） |
| `POST` | `/api/v1/conversations/{id}:unarchive` | 取消归档；推 `CONV_UPDATED{fields:["status"]}`（R14） |
| `GET` | `/api/v1/conversations/{id}/members` | 成员列表，含 `joinedSeq`（R11） |
| `POST` | `/api/v1/conversations/{id}/members` | 添加成员（重入复用原记录，`SINCE_JOIN` 同步重置 `joinedSeq` 与游标，R14） |
| `DELETE` | `/api/v1/conversations/{id}/members/{memberId}` | 移除成员并立即推 `KICK(scope=CONVERSATION, reason=REMOVED)` |
| `POST` | `/api/v1/conversations/{id}:read` | 上报已读 `{ "seq": 1024 }`，按 R9 钳位并向本人其他在线端推 `UNREAD` |

### 3.2 消息与流式快照接口（`MessageController`，`phase1-api.md §7 & §17.4`）

| 方法 | 路径 | 说明 |
|---|---|---|
| `POST` | `/api/v1/conversations/{id}/messages` | 发送消息（`clientMsgId` 幂等 / `COMMON_4092`、`agentReadable` 快照 R10、结构化 `@` 含 `seq` R8、推进发送者游标 R9） |
| `GET` | `/api/v1/conversations/{id}/messages` | 拉取历史/补齐（`?afterSeq=&beforeSeq=&limit=`；严格落实 R2 `nextSeq` 与 `SINCE_JOIN` 过滤） |
| `GET` | `/api/v1/conversations/{id}/messages/{messageId}` | 单条消息详情 |
| `GET` | `/api/v1/conversations/{id}/messages:around` | 以 `seq` 为中心拉取上下文（`?seq=&before=20&after=20`） |
| `POST` | `/api/v1/messages/{messageId}:recall` | 撤回消息（时间窗口 120s，管理员不受限）；同事务追加占新 `seq` 的 `SYSTEM/ASIDE` `MESSAGE_RECALLED` 墓碑（R4） |
| `POST` | `/api/v1/messages:linkTask` | 选定消息关联到已有任务（`RELATED`） |
| `GET` | `/api/v1/me/mentions` | 跨会话查询「@我」提及列表（`?unreadOnly=&limit=`） |
| `GET` | `/api/v1/activations/{activationId}/stream-snapshot` | 查询流式草稿完整快照，用于断线续看与 `deltaSeq` 跳号补齐（R5 / R6） |

---

## 4. WebSocket 协议说明（`/ws`，`@ConditionalOnTeamsRole(TeamsRole.GATEWAY)`）

1. **建链认证**：客户端连接 `wss://<host>/ws?ticket=<ticket>`；服务端调用 `IamFacade.verifyAndConsumeWsTicket(ticket)` 原子核销。成功发送 `AUTH_OK{userId, serverTime}`；失败发送 `AUTH_FAIL{code:"WS_4011", message}` 并以关闭码 `4001` 断开。
2. **心跳**：客户端发 `PING`，服务端回 `PONG{serverTime}`。
3. **订阅与补齐（`SUB` / `SYNC` / `SUB_ACK`）**：
   - 无权限返回 `SUB_FAIL{conversationId, code:"IM_4031"}`。
   - `lastSeq` 可省略（R13）；传入 `lastSeq < serverLastSeq` 时先发 `SYNC` 再发 `SUB_ACK`：
     - 差距 `> 500`：返回 `SYNC{messages:[], nextSeq:lastSeq, hasMore:true, truncated:true}`，客户端改走 HTTP 分页（R13）。
     - 差距 `≤ 500`：普通单批最多推 100 条，`hasMore=true` 时客户端按 `afterSeq=nextSeq` 继续拉取。
   - `SUB_ACK` 返回 `lastSeq`、`activeDrafts`（R5）与 `readOnly`（已归档会话允许订阅并返回 `readOnly:true`，R14）。
4. **已读同步（`READ` → `UNREAD`）**：处理客户端 `READ` 帧，按 R9 更新游标并向本人其他在线端推送 `UNREAD`。
5. **实时推送与强踢**：支持 `PUSH(NEW/RECALLED)`、`CONV_UPDATED`、`UNREAD`、`STREAM_START/DELTA/TOOL/PLAN/END/ABORT`、`KICK(scope=CONVERSATION|CONNECTION)`。

---

## 5. 对外 `ImFacade` 与领域事件

### 5.1 `ImFacade`（`com.cimi.teams.im.api.ImFacade`）

- `createTeamChannel` / `createTaskThread`：创建团队群组与任务会话。
- `sendMessage` / `sendSystemOrCardMessage`：发送普通/Agent 消息、系统消息与任务卡片（支持同事务写入 `link_type=CARD`，R12）。
- `recallMessage`：撤回并追加墓碑消息。
- `readMessagesAfterSeq`：按 `afterSeq` 读取增量消息（`agentView=true` 时自动过滤 `agent_readable=false` 且仍推进 `nextSeq`，R2/R10）。
- `linkMessageToTask`：建立 `SOURCE`/`RELATED`/`CARD` 关联。
- `publishStreamFrame` / `getStreamSnapshot`：流式草稿帧推送与快照查询（Redis 计数器 `act:draft:{draftId}:seq`，R5/R6）。
- `kickUserConnections`：强制断开用户所有在线 WebSocket 连接。

### 5.2 发布与监听的领域事件

- **发布**：
  - `MessageCreatedEvent`（`im.message.created`）：含 `conversationId`、`teamId`、`messageId`、`seq`、`senderType`、`interactionMode`、`agentReadable`、`mentions`、`chainDepth` 等，供 `router` / `search` / `notification` 监听。
  - `MessageRecalledEvent`（`im.message.recalled`）：含原消息与墓碑消息序号，供 `mailbox` 取消未领取待办。
- **监听**：
  - `TeamCreatedEvent` → 自动建团队默认主群。
  - `TeamArchivedEvent` → 归档团队全部活跃会话并广播 `CONV_UPDATED`。
  - `TeamMemberRemovedEvent` → 同步移出会话成员并推 `KICK(REMOVED)`。
  - `UserDisabledEvent` → 强制断开用户全部连接并推 `KICK(REVOKED)`。

---

## 6. 测试验证

执行命令（在 `cimiteam-controller/` 目录下，使用 JDK 17）：

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home \
  ./mvnw -pl teams-app -am \
  -Dtest="com.cimi.teams.im.*.*Test,ArchitectureTest,ModularityTest" \
  -Dsurefire.failIfNoSpecifiedTests=false test spotless:check
```

核心测试覆盖：
- `UnreadCalculatorTest`：99 上限与溢出标记、R9 游标防回退/防越界钳位、发送者游标推进、`SINCE_JOIN` 下界。
- `StreamTerminationMapperTest`：R6 全部 5 类 Activation 终态/宕机对账场景的 `STREAM_END`/`STREAM_ABORT` 映射。
- `ImDomainRulesTest`：内容长度校验（`IM_4222`）、撤回时间窗口与管理员绕过（`IM_4221`）、`SYNC` 500 截断、`ASIDE` 仅群聊约束。
- `ImConversationServiceTest`：团队群组初始化、R14 `SINCE_JOIN` 重入复用与游标重置、R9 已读钳位与多端 `UNREAD` 推送、R14 归档/取消归档广播。
- `ImMessageServiceTest`：R10 `agentReadable` 快照、R8 `mention.seq`、R9 发送者游标推进、R3 跨会话 `clientMsgId` 冲突 `COMMON_4092`、R4 撤回同事务追加 `SYSTEM/ASIDE` 墓碑、R2 `afterSeq`/`beforeSeq` `nextSeq` 规则。
- `ImStreamServiceTest` & `RedisStreamDraftStoreTest`：R5 `act:draft:{draftId}:seq` 递增与 R6 `YIELDED` 无文本中止帧。
- `ImDomainEventListenerTest`：跨模块 4 类事件联动。
- `ImControllerTest` & `ImWebSocketHandlerTest`：`TeamsRole.API`/`TeamsRole.GATEWAY` 角色隔离、REST 统一响应信封、WS 票据核销 `4001`、`SUB`（省略 `lastSeq` / 差距 > 500 截断 / 普通补齐 / `activeDrafts` / `readOnly:true`）、`PING/PONG`、`READ`、`KICK`。
- `ArchitectureTest` & `ModularityTest`：验证 `im.domain` 零框架依赖及 Spring Modulith 模块边界合规。

## V26 消息与会话设置

路径前缀为 `/api/v1/conversations/{conversation}`。请求使用登录用户身份。

- PUT `/messages/{id}/text` 传 version（初始 0）和 text。仅原作者可编辑未撤回的人类文本消息。返回新版本号，保留原 seq 和提及关系。提交后推送 EDITED，不发布新消息事件。作者 GET `/messages/{id}/revisions` 获取历史。
- PUT `/messages/{id}/marks/{kind}?enabled=true` 标记，false 取消。FAVORITE 私有，DECISION 和 IMPORTANT 由会话成员共享。GET `/marks` 查询当前用户可见的标记。
- PUT `/preferences` 传 pinned 和 muted。置顶影响会话排序。免打扰阻止该会话和消息引用的 NOTIFY 提醒，保留站内记录。
- 团队 Owner 或 Admin PUT `/policy` 传 historyVisibility（ALL 或 SINCE_JOIN）、adminsOnly 和 agentInitiation。后者为 false 时 Agent 只能回复已有消息。

WebSocket SEND 的 data 使用 HTTP 发消息字段并附带 conversationId，登录主体固定取一次性票据对应用户。成功回复 SEND_ACK，带原帧 id、clientMsgId、messageId、seq。请求参数错误或业务拒绝回复 SEND_FAIL。已订阅且仍是活跃成员的用户可发送 TYPING，服务端只广播该用户的成员 ID，不存储输入内容。

参见[二期接口、升级与验收记录](phase2-acceptance.md)。

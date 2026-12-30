# 站内通知模块文档（`notification`）

> 本文档说明 `teams-app` 中 `com.cimi.teams.notification`（站内通知、未读计数、标记已读与实时提醒）业务模块的职责边界、六边形分层架构、Flyway 表结构、对外 `NotificationFacade` 与领域事件契约、REST 接口及单元测试覆盖情况。
> 架构与接口权威来源：[一期数据库表结构](../architecture/java/phase1-db-schema.md)（§0.2、§15.2）、[一期对外接口文档](../architecture/java/phase1-api.md)（§13、§17）与 [功能清单](../architecture/java/backend-java-features.md)（NT-001 ~ NT-003）。

---

## 1. 功能总览（NT-001 ~ NT-003）

| 编号 | 功能 | 核心业务规则 |
|---|---|---|
| NT-001 | 站内通知 | 支持待办、@我、任务状态、审批与系统通知；入库前校验接收人、类别、优先级、标题（≤ 256）与正文（≤ 1024）非空合法 |
| NT-002 | 通知列表 / 未读计数 / 已读 / 全部已读 | 游标分页按 `(create_time DESC, id DESC)` 排序，支持 `category` 与 `unreadOnly` 筛选；未读数超过 99 时截断为 `99` 并置 `unreadOverflow=true`（`displayText="99+"`）；单条已读校验归属防止跨用户越权并保持幂等 |
| NT-003 | 实时提醒 | 通知持久化后在同一事务内发布 `NotificationCreatedEvent`（`notification.created`），供下游 WebSocket 网关订阅并向在线接收人推送 `NOTIFY` 帧 |

---

## 2. 六边形包结构

```text
com.cimi.teams.notification
├── package-info.java                              # @ApplicationModule(displayName = "Notifications")
├── api/                                           # @NamedInterface("api") — 唯一对外可见包
│   ├── package-info.java
│   ├── NotificationFacade.java                    # 跨模块门面契约
│   ├── SendNotificationCommand.java               # 发送站内通知命令
│   ├── NotificationDto.java                       # 站内通知 DTO
│   ├── UnreadCountDto.java                        # 未读计数 DTO（含 99 溢出标志与角标文案）
│   └── NotificationCreatedEvent.java              # 站内通知创建领域事件 (notification.created)
├── domain/                                        # 纯 Java 领域层（零 Spring/MyBatis/Kafka 依赖）
│   ├── NotificationCategory.java                  # TODO / MENTION / TASK / APPROVAL / SYSTEM
│   ├── NotificationPriority.java                  # NORMAL / HIGH / URGENT
│   └── NotificationUnreadPolicy.java              # 99 上限展示规则、标题/正文非空校验、分页与游标编解码
├── application/                                   # 用例编排与事务边界
│   └── NotificationApplicationService.java        # 实现 NotificationFacade 与 NT-001 ~ NT-003
├── infrastructure/                                # MyBatis-Plus 持久化适配器
│   ├── NotificationEntity.java                    # 映射 nt_notification（继承 BaseEntity）
│   └── NotificationMapper.java                    # @Mapper
└── adapter/                                       # REST 入站适配器
    ├── MarkAllReadResponse.java                   # 全部已读响应体
    └── NotificationController.java                # @ConditionalOnTeamsRole(TeamsRole.API)
```

---

## 3. 数据库表结构（`V10__notification_tables.sql`）

脚本位置：`cimiteam-controller/teams-app/src/main/resources/db/migration/V10__notification_tables.sql`。

`nt_notification` 表包含全部 6 个公共字段（`id`、`is_delete`、`create_by`、`create_time`、`update_by`、`update_time`）及以下业务字段与索引：

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| `user_id` | `varchar(64)` | `not null` | 接收人用户 ID |
| `category` | `varchar(32)` | `not null` | 通知类别：`TODO` / `MENTION` / `TASK` / `APPROVAL` / `SYSTEM` |
| `type` | `varchar(32)` | `not null` | 通知细分类型（如 `TODO_ASSIGNED`、`MENTIONED`、`TASK_STATUS`、`ACCEPTANCE_RESULT`、`GUARD_BLOCKED` 等） |
| `priority` | `varchar(16)` | `not null default 'NORMAL'` | 优先级：`NORMAL` / `HIGH` / `URGENT` |
| `title` | `varchar(256)` | `not null` | 通知标题 |
| `body` | `varchar(1024)` | `not null` | 通知正文 |
| `ref_type` | `varchar(32)` | 可空 | 关联对象类型（`TODO` / `MESSAGE` / `TASK` / `TEAM`） |
| `ref_id` | `varchar(64)` | 可空 | 关联对象 ID |
| `link` | `varchar(512)` | 可空 | 前端跳转路径 |
| `is_read` | `int2` | `not null default 0` | 已读标记（0 未读，1 已读） |
| `read_at` | `timestamp` | 可空 | 已读时间（北京时间） |

**索引设计（均带 `WHERE is_delete = 0` 部分索引过滤逻辑删除记录）**：

- `idx_nt_notification_user_read_time (user_id, is_read, create_time DESC) WHERE is_delete = 0`
- `idx_nt_notification_user_time (user_id, create_time DESC) WHERE is_delete = 0`
- `idx_nt_notification_user_unread (user_id) WHERE is_delete = 0 AND is_read = 0`
- `idx_nt_notification_user_category_time (user_id, category, create_time DESC) WHERE is_delete = 0`

---

## 4. 对外契约（`NotificationFacade` 与领域事件）

### 4.1 `NotificationFacade`

| 方法 | 说明 |
|---|---|
| `sendNotification(SendNotificationCommand)` | 校验并写入站内通知，发布 `NotificationCreatedEvent` |
| `countUnread(String userId)` | 统计用户未读通知数，返回 `UnreadCountDto(unreadCount, unreadOverflow, displayText)` |
| `listMyNotifications(userId, category, unreadOnly, cursor, limit)` | 游标分页查询用户通知，支持按类别与未读筛选 |
| `markRead(String userId, String notificationId)` | 单条标已读；校验归属防跨用户越权（`COMMON_4030`），已读时幂等返回 |
| `markAllRead(String userId)` | 将用户全部未读通知标记为已读，返回更新条数 |

### 4.2 领域事件 `NotificationCreatedEvent`

- 事件类型：`notification.created`
- 聚合根 ID：`notificationId`
- 载荷字段对齐 `phase1-api.md §17` WebSocket `NOTIFY` 帧：`notificationId`、`userId`、`category`、`type`、`priority`、`title`、`refType`、`refId`、`link`、`occurredAt`。

---

## 5. REST 接口（`NotificationController`）

基础路径：`/api/v1/me/notifications`，仅在 `TeamsRole.API` 角色启用时装配。

| 方法 | 路径 | 说明 | 功能 | 权限 |
|---|---|---|---|---|
| `GET` | `/api/v1/me/notifications` | 通知列表 `?category=&unreadOnly=&cursor=&limit=` | NT-002 | 登录用户 |
| `GET` | `/api/v1/me/notifications/unread-count` | 未读通知数（≤ 99 上限与溢出标志） | NT-002 | 登录用户 |
| `POST` | `/api/v1/me/notifications/{id}:read` | 标记单条通知已读（跨用户返回 403 `COMMON_4030`） | NT-002 | 登录用户 |
| `POST` | `/api/v1/me/notifications:readAll` | 标记全部未读通知已读，返回 `{ "updatedCount": N }` | NT-002 | 登录用户 |

---

## 6. 单元测试覆盖

| 测试类 | 覆盖范围 |
|---|---|
| `NotificationUnreadPolicyTest` | 99 上限展示与溢出判断、负数钳制、标题/正文非空与长度校验、分页 limit 边界、游标编解码与非法游标拒绝、类别与优先级枚举解析 |
| `NotificationApplicationServiceTest` | 发送通知入库与 `NotificationCreatedEvent` 发布、参数校验、按类别/未读游标分页（`hasMore` 与 `nextCursor`）、未读数 99 溢出、单条已读幂等、不存在返回 404 与跨用户越权返回 403、全部标已读 |
| `NotificationControllerTest` | 4 个 REST 端点路由、查询参数透传、统一 `ApiResponse` 信封格式及跨用户越权 403 错误映射 |
| `ArchitectureTest` / `ModularityTest` | 验证 `com.cimi.teams.notification.domain` 零框架依赖及 Spring Modulith 模块边界合规 |

## 三期个人设置与实时提醒（V48）

`GET /api/v1/me/settings` 返回当前真人用户的设置。用 `PUT` 将完整设置连同当前 version 提交到同一路径。初始版本为 0，并发覆盖返回 COMMON_4090。接口不接受替他人配置的用户 ID。

```json
{
  "version": 0,
  "settings": {
    "language": "zh-CN",
    "zone": "Asia/Shanghai",
    "quietStart": "22:00:00",
    "quietEnd": "07:00:00",
    "channels": {"WEBSOCKET": ["TODO", "MENTION", "TASK", "APPROVAL", "SYSTEM"]},
    "batchSeconds": 30
  }
}
```

- 默认使用中文、上海时区，WebSocket 全类别即时提醒。未配置的渠道或类别关闭。EMAIL 和 ENTERPRISE_IM 需部署外部通知网关并由用户显式订阅。语言设置供客户端读取。
- 两个时间同时为空表示不启用免打扰。按用户时区计算，含开始时间，不含结束时间，允许跨午夜。静音影响实时推送，站内列表和未读数仍完整保留。
- batchSeconds 取 0–300。0 立即发送。普通提醒按接收人、类别和类型合并，从首条起计时。SCHEDULER 按 teams.notification.flush-ms（默认 1000 毫秒）扫描，使用 SKIP LOCKED 领取到期批次。仅选取仍未读的通知，取最近一条作为代表，count 表示该批未读条数。HIGH、URGENT 和消息或会话引用不等待聚合，但仍受免打扰约束。
- 事务提交后通过 Redis Pub/Sub 的 teams:notification:ready 发布通知 ID 和条数。GATEWAY 从数据库解析收件人并复核已读、偏好和消息可见性，向该用户的已连接设备发送 NOTIFY。data.notification 含 id、type、title、refType、refId、link 和 count。实时帧为尽力投递，离线或 Redis 不可用时通过站内列表恢复。

## 三期通知模板（NT-007、AD-013，V49）

仅超级管理员可通过 `GET /api/v1/admin/notification-templates` 读取所有已配置模板。按类别和细分类型调用 `PUT /api/v1/admin/notification-templates/TASK/TASK_DONE` 可新增或修改模板。

```json
{
  "title": "【任务】{title}",
  "body": "{body}",
  "enabled": true,
  "expectedVersion": 0,
  "reason": "统一任务完成提醒"
}
```

- 初次创建传 0，后续修改传查询结果中的 version。停用时提交完整内容并将 enabled 设为 false。版本冲突时需刷新。每次成功写入都记录 notification.template.update 审计，含版本、启用状态及修改原因（必填，最多 256 字符）。
- 标题和正文分别限制为 256 和 1024 字符。只支持 `{title}`、`{body}` 和 `{type}`，按原始数据替换一次。标题会出现在实时提醒中，因此禁止在标题中使用 `{body}`。
- 发送时按类别、类型精确匹配。无启用模板或替换后任一字段过长时，保留整条原文。模板变更只影响新通知，不修改已入库的内容、收件人、优先级或链接。

## 外部提醒（V54，NT-004）

未配置 teams.notification.relay-url 时默认不创建外发任务。各角色需使用一致配置，地址为不含用户信息、查询参数和片段的 HTTPS URL。teams.notification.relay-token 由部署系统注入。需要受信通知网关按平台 userId 查找已验证的邮箱或企业 IM 身份，网关负责实际渠道投递。

- GATEWAY 每 10 秒刷新当前有连接的用户在 Redis 的在线标记，30 秒过期。普通通知等待 45 秒后检查，在线则跳过。TODO_OVERDUE_ESCALATED 不等待也不判断在线。每个渠道独立订阅，创建和投递时均检查类别及免打扰。发送前复核账号有效、通知未读。跳过的提醒保留在站内。
- SCHEDULER 默认每 5 秒扫描一次（teams.notification.delivery-ms），每轮最多处理 20 条。领取使用 SKIP LOCKED，30 秒后允许接管未回写的任务。失败按 30、60、120、240 秒重试，最多尝试 5 次。可按 nt_external_delivery.status 查询 PENDING、SENDING、SENT、SKIPPED、FAILED。
- 网关需接受 POST JSON、Bearer 凭证及 Idempotency-Key 请求头。相同 deliveryId 必须幂等。2xx 表示网关受理，最终是否到达用户由网关确认。请求不跟随重定向，正文不含站内标题、正文、跳转地址或用户联系方式。

```json
{
  "deliveryId": "delivery-id",
  "userId": "user-id",
  "channel": "ENTERPRISE_IM",
  "notificationId": "notice-id",
  "category": "TODO",
  "language": "zh-CN",
  "overdue": true
}
```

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

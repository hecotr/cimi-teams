# 协作会话与成员会话模块文档（`session`）

> 本文档说明 `teams-app` 中 `com.cimi.teams.session`（Team Session、Member Session、Provider Session 绑定、`consumed_seq` 消费游标推进、MCP 短期凭证签发/校验/换主作废及成员移除级联吊销）业务模块的职责边界、六边形分层架构、Flyway 表结构（`V13__session_tables.sql`）、对外 `SessionFacade` 契约、只读 REST 接口及单元测试覆盖情况。
> 架构与接口权威来源：[一期数据库表结构](../architecture/java/phase1-db-schema.md)（§0.2、§7、R19、R24）与 [一期对外接口文档](../architecture/java/phase1-api.md)（§18.2、§18.4、§19.1、R24）。

---

## 1. 功能总览

| 能力域 | 核心规则 |
|---|---|
| Team Session（协作会话） | 每个 IM 会话绑定一个 `sess_team_session`：团队群组对应 `DISCUSSION`，任务会话对应 `TASK`；支持幂等创建与复用，自动绑定团队配置版本与生效协作定义版本快照 |
| Member Session（成员会话） | 同一协作会话内，同一 Agent 成员默认复用一个成员会话（`ACTIVE` / `PAUSED`）；真人成员不建成员会话；停用或已移除 Agent 禁止创建 |
| Provider Session 绑定 | 首次 Turn 完成后回填执行提供方会话 ID（如 OpenCode ACP `sessionId`），用于后续 Turn 会话复用 |
| `consumed_seq` 单调推进（R19） | 记录 Agent 成员在所属 IM 会话中已注入上下文的消息位置；仅在 Activation 进入 `SUCCEEDED` 或 `YIELDED` 时调用推进，严格单调递增，乱序/旧序号幂等忽略且永不回退 |
| MCP 短期凭证生命周期（R24） | `issueMcpCredential` 生成 256-bit 高熵随机令牌（`cimi_mcp_` 前缀），仅在返回值中出现一次，数据库仅保存 SHA-256 哈希、TTL 过期时间与 `credential_worker_id`；重签即覆盖作废旧凭证 |
| MCP 鉴权与换主作废（R24） | `validateMcpCredential` 校验哈希（常量时间比对）、未吊销、未过期、成员会话与协作会话均 `ACTIVE`、且 `mb_lease.holder_worker_id = credential_worker_id`，不满足统一抛 `MCP_4031`；`revokeCredentialIfHolderChanged` 供 `ClaimBatch` 换主时立即作废旧 Worker 凭证 |
| 成员移除实时吊销 | 监听 `org.api.TeamMemberRemovedEvent`，同步吊销被移除成员名下全部成员会话的 MCP 凭证并将成员会话置为 `CLOSED` |

---

## 2. 六边形包结构

```text
com.cimi.teams.session
├── package-info.java                              # @ApplicationModule(displayName = "Sessions")
├── api/                                           # @NamedInterface("api") — 唯一对外可见包
│   ├── package-info.java
│   ├── SessionFacade.java                         # 跨模块同步门面契约
│   ├── TeamSessionDto.java                        # 协作会话 DTO
│   ├── MemberSessionDto.java                      # 成员会话 DTO（不暴露 mcp_credential_hash）
│   ├── IssuedMcpCredentialDto.java                # MCP 凭证签发结果 DTO（含一次性 rawToken）
│   └── McpCredentialPrincipalDto.java             # MCP 鉴权通过后的调用者身份主体 DTO
├── domain/                                        # 纯 Java 领域层（零 Spring/MyBatis/Kafka 依赖）
│   ├── TeamSessionStatus.java                     # ACTIVE / PAUSED / COMPLETED / CANCELLED / ARCHIVED
│   ├── TeamSessionKind.java                       # DISCUSSION / TASK
│   ├── MemberSessionStatus.java                   # ACTIVE / PAUSED / CLOSED
│   └── McpCredentialToken.java                    # 高熵令牌生成、SHA-256 哈希、常量时间比对、TTL/workerId/consumed_seq 规则
├── application/                                   # 用例编排、事务边界与领域事件监听
│   └── SessionApplicationService.java             # 实现 SessionFacade 并监听 TeamMemberRemovedEvent
├── infrastructure/                                # MyBatis-Plus 持久化层
│   ├── TeamSessionEntity.java                     # 映射 sess_team_session（继承 BaseEntity + @Version）
│   ├── TeamSessionMapper.java                     # @Mapper
│   ├── MemberSessionEntity.java                   # 映射 sess_member_session（继承 BaseEntity + @Version）
│   └── MemberSessionMapper.java                   # @Mapper
└── adapter/                                       # REST 入站适配器
    └── SessionController.java                     # @ConditionalOnTeamsRole(TeamsRole.API)
```

---

## 3. 数据库表结构（`V13__session_tables.sql`）

脚本位置：`cimiteam-controller/teams-app/src/main/resources/db/migration/V13__session_tables.sql`。

两张表均包含完整 6 个公共字段（`id`、`is_delete`、`create_by`、`create_time`、`update_by`、`update_time`）及乐观锁 `version` 字段，所有逻辑删除索引均带 `WHERE is_delete = 0`。

| 表名 | 关键业务字段 | 索引与约束 |
|---|---|---|
| `sess_team_session` | `team_id`、`kind`、`team_version_id`、`collab_definition_version_id`、`snapshot`（`jsonb`）、`root_task_id`、`conversation_id`、`status`、`agent_turn_count`、`closed_at`、`version` | `idx_sess_team_session_team_kind_status (team_id, kind, status) WHERE is_delete = 0`、`uk_sess_root_task (root_task_id) WHERE root_task_id IS NOT NULL AND is_delete = 0`、`idx_sess_team_session_conversation (conversation_id) WHERE is_delete = 0` |
| `sess_member_session` | `team_session_id`（FK → `sess_team_session.id`）、`team_member_id`、`agent_definition_version_id`、`provider_code`、`provider_session_id`、`status`、`paused_reason`、`mcp_credential_hash`、`credential_worker_id`（R24）、`credential_issued_at`、`credential_expires_at`、`credential_revoked_at`、`consumed_seq`（R19）、`last_turn_at`、`isolated_reason`、`version` | `uk_member_session_active (team_session_id, team_member_id) WHERE status IN ('ACTIVE', 'PAUSED') AND is_delete = 0`、`uk_member_session_credential (mcp_credential_hash) WHERE mcp_credential_hash IS NOT NULL AND is_delete = 0`、`idx_sess_member_session_member (team_member_id) WHERE is_delete = 0` |

---

## 4. MCP 凭证签发与 R24 校验流程

```mermaid
sequenceDiagram
    participant Worker as Worker 进程
    participant MB as Mailbox (ClaimBatch)
    participant Sess as SessionFacade
    participant MCP as MCP Server

    MB->>Sess: revokeCredentialIfHolderChanged(memberSessionId, newWorkerId)
    Note over Sess: 若原 credential_worker_id != newWorkerId<br/>立即清空旧 hash 并写入 credential_revoked_at
    Worker->>Sess: issueMcpCredential(memberSessionId, workerId, ttl)
    Sess-->>Worker: rawToken（仅返回一次，库内仅存 SHA-256 哈希与 workerId）
    Worker->>MCP: Authorization: Bearer <rawToken>
    MCP->>Sess: validateMcpCredential(rawToken, lease.holderWorkerId)
    alt 哈希匹配 & 未吊销 & 未过期 & 会话 ACTIVE & workerId 一致
        Sess-->>MCP: McpCredentialPrincipalDto
    else 任一校验失败
        Sess-->>MCP: BizException(MCP_4031)
    end
```

---

## 5. 对外契约（`SessionFacade`）

| 方法 | 说明 |
|---|---|
| `TeamSessionDto ensureTeamSession(String teamId, String kind, String conversationId, String rootTaskId)` | 幂等创建或复用团队协作会话（`DISCUSSION` 按会话复用，`TASK` 按 `rootTaskId` 复用） |
| `List<TeamSessionDto> listTeamSessions(String teamId)` | 查询团队下全部协作会话列表（按创建时间倒序） |
| `MemberSessionDto ensureMemberSession(String teamSessionId, String teamMemberId)` | 幂等创建或复用 Agent 成员会话，拒绝真人成员、已移除成员及已停用 Agent |
| `Optional<MemberSessionDto> findMemberSessionById(String memberSessionId)` | 按成员会话 ID 查询详情 |
| `Optional<MemberSessionDto> findMemberSessionByTeamAndMember(String teamSessionId, String teamMemberId)` | 按协作会话 ID 与成员 ID 查询活跃/暂停中的成员会话 |
| `MemberSessionDto updateProviderSessionId(String memberSessionId, String providerSessionId)` | 回填或更新执行提供方会话 ID（如 OpenCode ACP `sessionId`） |
| `MemberSessionDto advanceConsumedSeq(String memberSessionId, long newConsumedSeq)` | 单调递增推进 `consumed_seq` 并刷新 `last_turn_at`（R19），旧序号幂等忽略 |
| `IssuedMcpCredentialDto issueMcpCredential(String memberSessionId, String workerId, Duration ttl)` | 签发或轮换 MCP 短期凭证，仅落库 SHA-256 哈希与 `credential_worker_id`（R24） |
| `McpCredentialPrincipalDto validateMcpCredential(String rawToken, String expectedHolderWorkerId)` | 校验 MCP 凭证哈希、过期、吊销、会话状态与 `workerId` 一致性，不通过抛 `MCP_4031`（R24） |
| `void revokeMcpCredential(String memberSessionId)` | 立即吊销指定成员会话的 MCP 凭证 |
| `boolean revokeCredentialIfHolderChanged(String memberSessionId, String newWorkerId)` | 租约换主时自动作废旧 Worker 绑定的 MCP 凭证（R24） |

---

## 6. REST 只读接口契约（`SessionController`）

基础路径：`/api/v1`（`@ConditionalOnTeamsRole(TeamsRole.API)`，需登录鉴权）。

| 方法 | 路径 | 说明 | 权限 |
|---|---|---|---|
| `GET` | `/api/v1/teams/{teamId}/sessions` | 查询指定团队的协作会话列表 | 登录用户 |
| `GET` | `/api/v1/member-sessions/{id}` | 查询指定成员会话详情（不存在返回 `404 COMMON_4040`） | 登录用户 |

---

## 7. 单元测试与架构验证

本地验证命令（JDK 17）：

```bash
cd cimiteam-controller
JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home \
  ./mvnw -pl teams-app -am \
  -Dtest="com/cimi/teams/session/**/*Test,ArchitectureTest,ModularityTest" \
  -Dsurefire.failIfNoSpecifiedTests=false \
  test spotless:check
```

| 测试类 | 用例数 | 覆盖范围 |
|---|---|---|
| `McpCredentialTokenTest` | 8 | 高熵随机令牌生成、SHA-256 哈希确定性与常量时间比对、TTL 默认值与边界校验、过期与吊销判断、R24 `workerId` 绑定校验、R19 `consumed_seq` 单调推进规则、状态与类型枚举解析 |
| `SessionApplicationServiceTest` | 8 | `ensureTeamSession` 幂等创建/复用、`ensureMemberSession` Agent 创建与真人拦截、`updateProviderSessionId`、`advanceConsumedSeq` 单调推进与防回退、`issueMcpCredential` 仅存哈希与 `workerId`、`validateMcpCredential` 全场景 `MCP_4031` 拦截、`revokeCredentialIfHolderChanged` 换主作废、`TeamMemberRemovedEvent` 级联吊销并关闭会话 |
| `SessionControllerTest` | 3 | `@ConditionalOnTeamsRole(TeamsRole.API)` 角色门禁、`GET /api/v1/teams/{teamId}/sessions` 与 `GET /api/v1/member-sessions/{id}` 正常响应及 `404 COMMON_4040` |
| `ArchitectureTest` & `ModularityTest` | 2 | 验证 `com.cimi.teams.session.domain` 零 Spring/MyBatis/Kafka 依赖及 Spring Modulith `@NamedInterface("api")` 边界合规 |

## V29 会话版本与并发创建

路由使用 SessionFacade.forMessage 定位协作会话。显式会话 ID 必须对应当前团队、聊天和 ACTIVE 会话。未传 ID 时按团队及聊天查找根任务，任务会话沿用根任务的 workflow_version_id，普通讨论在首次创建时绑定团队当前版本。后续发布不会切换已存在的会话。旧数据中没有绑定版本的根任务在首次建会话时使用团队生效版本。

首次创建按团队和聊天加事务锁并重新查询，已有会话直接复用。消息路由、Guard、领取并发限制及 Worker 上下文读取同一协作版本。成员活跃状态和预算仍实时检查。验证订阅与人工 @ 均先取得会话再加验证记录锁。

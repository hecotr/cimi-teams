# Workspace、文件与产物模块文档（`workspace`）

> 本文档说明 `teams-app` 中 `com.cimi.teams.workspace`（Team/Task Workspace、文件元数据与上传下载适配、文件锁、Artifact 产物与版本发布）业务模块的职责边界、六边形分层架构、Flyway 表结构、对外 `WorkspaceFacade` 与领域事件契约、REST 接口及单元测试覆盖情况。
> 架构与接口权威来源：[一期数据库表结构](../architecture/java/phase1-db-schema.md)（§0.2、§13）、[一期对外接口文档](../architecture/java/phase1-api.md)（§10）、[Java 后端技术架构](../architecture/java/backend-java-imple.md)（§6、§7）与 [功能清单](../architecture/java/backend-java-features.md)（FA-001 ~ FA-005、FA-007 ~ FA-009、FA-011、FA-012）。

---

## 1. 功能总览（FA-001 ~ FA-005、FA-007 ~ FA-009、FA-011、FA-012）

| 编号 | 功能 | 核心业务规则 |
|---|---|---|
| FA-001 | Team Workspace 管理 | 幂等创建 `TEAM` Workspace；支持目录树浏览、multipart 上传、新建目录、重命名/移动、删除；路径严格防穿越且写操作校验非他人持锁 |
| FA-002 | Task Workspace 自动创建 | 根任务启动时通过 `WorkspaceFacade.ensureTaskWorkspace` 幂等创建 `TASK` Workspace |
| FA-003 | Task Workspace 浏览 | 目录树列出条目并附带当前有效文件锁状态；文本文件在线预览（≤ 1 MB）；文件流下载 |
| FA-004 | 文件上传 / 下载 | 经 `FileStorageAdapter` 屏蔽底层文件服务（不耦合 S3），提供预签名上传初始化、大小/SHA-256 校验完成确认（不一致返回 `FILE_4222`）及短期预签名下载地址 |
| FA-005 | 文件锁 | 租约（10~1800s，默认 300s）+ 单调递增 `fencingToken`；他人未过期持锁拒绝（`WSP_4231`）；同一持有者允许续期；已过期锁自动标记 `EXPIRED` 并允许接管；持有者正常释放（`RELEASED`），团队管理员可强制释放（`FORCE_RELEASED`） |
| FA-007 | Workspace 归档 | 将 Workspace 置为 `ARCHIVED` 只读状态，禁止新增/覆盖/移动/删除与加锁 |
| FA-008 | 发布产物 | 从 Workspace 已有文件发布不可变产物版本（`v1/v2/...` 递增），支持 `Idempotency-Key` 幂等去重，源文件不存在返回 `ART_4221`，发布成功后触发 `ArtifactPublishedEvent` |
| FA-009 | 产物版本列表 / 详情 | 不可变版本历史（按 `versionNo` 降序），版本状态按 R30 严格约束为 `PUBLISHED → ACCEPTED / REJECTED` |
| FA-011 | 产物可见范围 | 支持 `TASK_MEMBERS` / `TEAM` 可见范围及描述修改，配合 `expectedVersion` 乐观锁（冲突返回 `COMMON_4090`） |
| FA-012 | 产物下载链接 | 校验团队成员权限后，经 `FileStorageAdapter` 生成短期预签名下载地址 |

---

## 2. 六边形包结构

```text
com.cimi.teams.workspace
├── package-info.java                              # @ApplicationModule(displayName = "Workspaces")
├── api/                                           # @NamedInterface("api") — 唯一对外可见包
│   ├── package-info.java
│   ├── WorkspaceFacade.java                       # 跨模块门面契约
│   ├── WorkspaceDto.java                          # Workspace 摘要/详情 DTO
│   ├── WorkspaceFileDto.java                      # 文件元数据 DTO
│   ├── WorkspaceTreeItemDto.java                  # 目录树条目 DTO（含当前锁信息）
│   ├── FileUploadInitDto.java                     # 预签名上传初始化 DTO
│   ├── FileDownloadUrlDto.java                    # 短期预签名下载地址 DTO
│   ├── FileLockDto.java                           # 文件锁 DTO
│   ├── ArtifactDto.java                           # 产物详情 DTO
│   ├── ArtifactVersionDto.java                    # 产物版本 DTO
│   ├── PublishArtifactResultDto.java              # 产物发布结果 DTO
│   ├── RegisterFileCommand.java                   # 跨模块文件登记命令
│   ├── PublishArtifactCommand.java                # 产物版本发布命令
│   └── ArtifactPublishedEvent.java                # 产物发布领域事件 (artifact.published)
├── domain/                                        # 纯 Java 领域层（零 Spring/MyBatis/Kafka 依赖）
│   ├── WorkspaceType.java                         # TEAM / TASK
│   ├── WorkspaceStatus.java                       # ACTIVE / ARCHIVED
│   ├── FileScopeType.java                         # MESSAGE / TEAM / TASK
│   ├── FileStatus.java                            # UPLOADING / READY / FAILED
│   ├── FileLockStatus.java                        # HELD / RELEASED / EXPIRED / FORCE_RELEASED
│   ├── ArtifactVisibility.java                    # TASK_MEMBERS / TEAM
│   ├── ArtifactVersionCommand.java                # ACCEPT / REJECT
│   ├── ArtifactVersionStatus.java                 # PUBLISHED -> ACCEPTED / REJECTED（内置 StateMachine）
│   └── WorkspacePathRules.java                    # 防路径穿越、路径规范化、大小/TTL/锁过期与持有者校验
├── application/                                   # 用例编排与事务边界
│   ├── InitFileUploadCommand.java
│   ├── FileContentResult.java
│   └── WorkspaceApplicationService.java           # 实现 WorkspaceFacade 与 FA 一期全部用例
├── infrastructure/                                # 持久化实体、Mapper 与文件存储适配器
│   ├── WorkspaceEntity.java                       # 映射 ws_workspace（继承 BaseEntity）
│   ├── WorkspaceFileEntity.java                   # 映射 ws_file（继承 BaseEntity）
│   ├── FileLockEntity.java                        # 映射 ws_file_lock（继承 BaseEntity）
│   ├── ArtifactEntity.java                        # 映射 ws_artifact（继承 BaseEntity + @Version）
│   ├── ArtifactVersionEntity.java                 # 映射 ws_artifact_version（继承 BaseEntity）
│   ├── WorkspaceMapper.java                       # @Mapper
│   ├── WorkspaceFileMapper.java                   # @Mapper
│   ├── FileLockMapper.java                        # @Mapper
│   ├── ArtifactMapper.java                        # @Mapper
│   ├── ArtifactVersionMapper.java                 # @Mapper
│   ├── FileStorageAdapter.java                    # 文件存储与预签名 URL 适配器接口（不耦合 S3）
│   └── LocalFileStorageAdapter.java               # 默认本地/预签名 URL 适配器实现
└── adapter/                                       # REST 入站适配器
    ├── InitFileUploadRequest.java
    ├── CompleteFileUploadRequest.java
    ├── CreateFolderRequest.java
    ├── MoveFileRequest.java
    ├── AcquireFileLockRequest.java
    ├── PublishArtifactRequest.java
    ├── UpdateArtifactRequest.java
    └── WorkspaceController.java                   # @ConditionalOnTeamsRole(TeamsRole.API)
```

---

## 3. 数据库表结构（`V9__workspace_tables.sql`）

脚本位置：[V9__workspace_tables.sql](../../cimiteam-controller/teams-app/src/main/resources/db/migration/V9__workspace_tables.sql)。

5 张表均包含完整 6 个公共字段（`id`、`is_delete`、`create_by`、`create_time`、`update_by`、`update_time`），所有逻辑删除唯一索引均带 `WHERE is_delete = 0`。

| 表名 | 关键业务字段 | 索引与约束 |
|---|---|---|
| `ws_workspace` | `type`、`team_id`、`task_id`、`root_path`、`status`、`archived_at` | `ck_ws_workspace_type`、`uk_ws_team (team_id) WHERE type = 'TEAM' AND is_delete = 0`、`uk_ws_task (task_id) WHERE task_id IS NOT NULL AND is_delete = 0`、`idx_ws_workspace_team_status` |
| `ws_file` | `workspace_id`（FK）、`rel_path`、`is_dir`、`file_service_id`、`name`、`size_bytes`、`mime_type`、`sha256`、`scope_type`、`scope_id`、`status` | `uk_ws_file_service_id`、`uk_ws_file_workspace_path`、`idx_ws_file_scope`、`idx_ws_file_workspace` |
| `ws_file_lock` | `workspace_id`（FK）、`rel_path`、`holder_member_id`、`activation_id`、`fencing_token`、`expires_at`、`status`、`released_at`、`released_by` | `uk_file_lock_held (workspace_id, rel_path) WHERE status = 'HELD' AND is_delete = 0`、`idx_ws_file_lock_workspace_status` |
| `ws_artifact` | `team_id`、`task_id`、`root_task_id`、`name`、`description`、`visibility`、`latest_version_no`、`created_by_member_id`、`version` | `idx_ws_artifact_task`、`idx_ws_artifact_root_task`、`uk_artifact_name (task_id, name) WHERE is_delete = 0` |
| `ws_artifact_version` | `artifact_id`（FK）、`version_no`、`source_path`、`file_service_id`、`content_hash`、`size_bytes`、`mime_type`、`note`、`status`、`published_by_member_id`、`activation_id`、`idempotency_key` | `uk_artifact_version (artifact_id, version_no) WHERE is_delete = 0`、`uk_artifact_publish_idem (artifact_id, idempotency_key) WHERE idempotency_key IS NOT NULL AND is_delete = 0` |

---

## 4. 对外契约（`WorkspaceFacade` 与领域事件）

### 4.1 `WorkspaceFacade`

| 方法 | 说明 |
|---|---|
| `WorkspaceDto ensureTeamWorkspace(String teamId, String operatorId)` | 幂等创建或返回团队 Workspace |
| `WorkspaceDto ensureTaskWorkspace(String teamId, String rootTaskId, String operatorId)` | 幂等创建或返回任务 Workspace |
| `WorkspaceFileDto registerFile(RegisterFileCommand command)` | 登记已就绪文件元数据（规范化路径，支持 Workspace 文件与消息附件） |
| `FileLockDto acquireFileLock(String workspaceId, String relPath, String holderMemberId, String activationId, Integer ttlSeconds)` | 申请/续期/过期接管文件锁，单调递增 `fencingToken` |
| `FileLockDto releaseFileLock(String lockId, String requesterMemberId, boolean forceAdmin)` | 释放文件锁（持有者释放或管理员强制释放） |
| `PublishArtifactResultDto publishArtifactVersion(PublishArtifactCommand command)` | 从 Workspace 文件发布递增版本号产物，支持幂等键并发布 `ArtifactPublishedEvent` |
| `ArtifactVersionDto markArtifactVersionAcceptance(String versionId, boolean accepted, String operatorId)` | 按 R30 状态机推进产物版本验收状态（`PUBLISHED → ACCEPTED / REJECTED`） |
| `Optional<ArtifactVersionDto> getArtifactVersion(String versionId)` | 按 ID 查询产物版本详情 |
| `List<WorkspaceFileDto> listWorkspaceFiles(String workspaceId, String pathPrefix)` | 按路径前缀列出 Workspace 文件 |

### 4.2 领域事件

- **`ArtifactPublishedEvent`**（`eventType = "artifact.published"`，实现 `DomainEvent`）：携带 `artifactId`、`artifactVersionId`、`versionNo`、`teamId`、`taskId`、`rootTaskId`、`artifactName`、`sourcePath`、`fileServiceId`、`contentHash`、`publishedByMemberId`、`occurredAt`。

---

## 5. REST 接口清单（`phase1-api.md §10`）

基础路径：`/api/v1`（仅在 `TeamsRole.API` 角色装配）。

| 分类 | 方法 | 路径 | 说明 |
|---|---|---|---|
| 文件 | `POST` | `/api/v1/files:initUpload` | 申请预签名上传地址 |
| 文件 | `POST` | `/api/v1/files/{id}:completeUpload` | 确认上传完成（校验大小与 SHA-256） |
| 文件 | `GET` | `/api/v1/files/{id}` | 查询文件信息 |
| 文件 | `GET` | `/api/v1/files/{id}:downloadUrl` | 获取短期下载地址 |
| Workspace | `GET` | `/api/v1/workspaces/{id}` | Workspace 详情 |
| Workspace | `GET` | `/api/v1/workspaces/{id}/tree?path=/&depth=1` | 列出目录树与文件锁状态 |
| Workspace | `GET` | `/api/v1/workspaces/{id}/files:content?path=` | 预览文本文件（≤ 1 MB） |
| Workspace | `GET` | `/api/v1/workspaces/{id}/files:download?path=` | 下载文件字节流 |
| Workspace | `POST` | `/api/v1/workspaces/{id}/files:upload` | 上传文件到 Workspace（multipart） |
| Workspace | `POST` | `/api/v1/workspaces/{id}/folders` | 新建目录 |
| Workspace | `POST` | `/api/v1/workspaces/{id}/files:move` | 重命名或移动文件 |
| Workspace | `DELETE` | `/api/v1/workspaces/{id}/files?path=` | 删除文件或目录 |
| 文件锁 | `GET` | `/api/v1/workspaces/{id}/locks` | 当前有效文件锁列表 |
| 文件锁 | `POST` | `/api/v1/workspaces/{id}/locks` | 人工申请文件锁 |
| 文件锁 | `DELETE` | `/api/v1/workspaces/{id}/locks/{lockId}` | 释放锁或管理员强制释放 |
| 产物 | `GET` | `/api/v1/tasks/{id}/artifacts?includeSubtasks=true` | 查询任务产物列表 |
| 产物 | `POST` | `/api/v1/tasks/{id}/artifacts:publish` | 发布产物版本（支持 `Idempotency-Key`） |
| 产物 | `GET` | `/api/v1/artifacts/{id}` | 产物详情 |
| 产物 | `PATCH` | `/api/v1/artifacts/{id}` | 修改描述与可见范围（支持 `expectedVersion`） |
| 产物 | `GET` | `/api/v1/artifacts/{id}/versions` | 产物版本列表 |
| 产物 | `GET` | `/api/v1/artifact-versions/{versionId}:downloadUrl` | 产物版本短期下载地址 |

---

## 6. 测试与架构校验

- `WorkspacePathRulesTest`：路径规范化与防路径穿越（`..`、`.`、空字节、`%2e%2e`）、锁冲突（`WSP_4231`）、同持有者续期、过期接管、释放权限与文件大小/TTL 边界校验。
- `ArtifactVersionStatusTest`：R30 状态机流转（`PUBLISHED → ACCEPTED / REJECTED`，终态禁止再次流转）。
- `WorkspaceApplicationServiceTest`：Team/Task Workspace 幂等创建、文件上传初始化与哈希校验、文件锁全生命周期、产物 v1/v2 递增发布与 `ArtifactPublishedEvent` 发布、验收状态流转与本地存储适配器联测。
- `WorkspaceControllerTest`：MockMvc 覆盖 `phase1-api.md §10` 全部 21 个 REST 接口。
- `ArchitectureTest` & `ModularityTest`：验证 `workspace.domain` 零框架依赖及 Spring Modulith 模块边界合规。

参见[二期接口、升级与验收记录](phase2-acceptance.md)。

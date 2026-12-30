package com.cimi.teams.workspace.api;

import java.util.List;
import java.util.Optional;

/**
 * Workspace、文件与产物模块对外门面契约（{@code workspace.api}）。
 *
 * <p>供 {@code org}、{@code task}、{@code approval}、{@code im}、{@code mcp}、{@code context} 等模块在不越过
 * Spring Modulith 边界的前提下管理 Workspace、文件元数据、文件锁与产物版本。
 */
public interface WorkspaceFacade {

  /**
   * 确保指定团队的 Team Workspace 存在（幂等创建或返回已有记录，FA-001）。
   *
   * @param teamId 团队 ID
   * @param operatorId 操作者 ID
   * @return Team Workspace DTO
   */
  WorkspaceDto ensureTeamWorkspace(String teamId, String operatorId);

  /**
   * 确保指定根任务的 Task Workspace 存在（幂等创建或返回已有记录，FA-002）。
   *
   * @param teamId 所属团队 ID
   * @param rootTaskId 根任务 ID
   * @param operatorId 操作者 ID
   * @return Task Workspace DTO
   */
  WorkspaceDto ensureTaskWorkspace(String teamId, String rootTaskId, String operatorId);

  /**
   * 登记已就绪的文件元数据（支持 Workspace 文件与独立消息附件，FA-004）。
   *
   * @param command 登记文件命令
   * @return 登记后的文件 DTO
   */
  WorkspaceFileDto registerFile(RegisterFileCommand command);

  /**
   * 申请或续期 Workspace 文件锁（租约 + fencing token，FA-005）。
   *
   * <p>若文件已被其他成员持有且未过期，抛出 {@code WSP_4231}；若已有锁已过期，自动将其标记为 {@code EXPIRED} 并递增 {@code fencingToken}
   * 接管。
   *
   * @param workspaceId Workspace ID
   * @param relPath 相对路径
   * @param holderMemberId 申请者成员 ID
   * @param activationId 关联的 Activation ID（可选）
   * @param ttlSeconds 租约时长（秒，为空默认 300，上限 1800）
   * @return 获取或续期后的文件锁 DTO
   */
  FileLockDto acquireFileLock(
      String workspaceId,
      String relPath,
      String holderMemberId,
      String activationId,
      Integer ttlSeconds);

  /**
   * 释放文件锁（持有者正常释放，或团队管理员强制释放，FA-005）。
   *
   * @param lockId 锁 ID
   * @param requesterMemberId 请求释放者 ID
   * @param forceAdmin 是否具备管理员强制释放权限
   * @return 释放后的文件锁 DTO
   */
  FileLockDto releaseFileLock(String lockId, String requesterMemberId, boolean forceAdmin);

  /**
   * 从 Workspace 文件发布新产物版本，版本号按 {@code v1/v2/...} 严格递增，并发布 {@link ArtifactPublishedEvent}（FA-008）。
   *
   * @param command 发布产物版本命令
   * @return 发布结果（含产物主体与新版本详情）
   */
  PublishArtifactResultDto publishArtifactVersion(PublishArtifactCommand command);

  /**
   * 标记产物版本验收结论（R30：{@code PUBLISHED → ACCEPTED} 或 {@code PUBLISHED → REJECTED}）。
   *
   * @param versionId 产物版本 ID
   * @param accepted {@code true} 表示验收通过（{@code ACCEPTED}），{@code false} 表示驳回（{@code REJECTED}）
   * @param operatorId 验收操作者 ID
   * @return 状态更新后的产物版本 DTO
   */
  ArtifactVersionDto markArtifactVersionAcceptance(
      String versionId, boolean accepted, String operatorId);

  /**
   * 按 ID 查询产物版本详情（FA-009）。
   *
   * @param versionId 产物版本 ID
   * @return 产物版本详情，不存在时返回 {@link Optional#empty()}
   */
  Optional<ArtifactVersionDto> getArtifactVersion(String versionId);

  /**
   * 列出指定 Workspace 下匹配路径前缀的文件列表（FA-003）。
   *
   * @param workspaceId Workspace ID
   * @param pathPrefix 路径前缀（为空或 {@code /} 表示列出全部）
   * @return 文件元数据列表
   */
  List<WorkspaceFileDto> listWorkspaceFiles(String workspaceId, String pathPrefix);

  boolean belongsToRoot(String versionId, String rootId);

  record ArtifactRef(String teamId, String taskId, String name, String visibility) {}

  Optional<ArtifactRef> artifactRef(String id);
}

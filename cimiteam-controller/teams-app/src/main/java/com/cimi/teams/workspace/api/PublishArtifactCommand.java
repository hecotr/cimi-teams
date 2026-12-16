package com.cimi.teams.workspace.api;

/**
 * 发布产物版本命令（FA-008）。
 *
 * @param teamId 所属团队 ID
 * @param taskId 所属任务 ID
 * @param rootTaskId 所属根任务 ID（为空时默认取 {@code taskId}）
 * @param workspaceId 来源 Workspace ID
 * @param sourcePath 来源文件在 Workspace 内的相对路径
 * @param artifactId 已有产物 ID（为空时按 {@code (taskId, artifactName)} 查找或新建）
 * @param artifactName 产物名称（新建产物时必填）
 * @param description 产物描述（可选）
 * @param note 本次版本说明（可选）
 * @param visibility 可见范围（{@code TASK_MEMBERS} / {@code TEAM}，默认 {@code TEAM}）
 * @param publishedByMemberId 发布者成员 ID
 * @param activationId 关联的 Agent Activation ID（可选）
 * @param idempotencyKey 发布幂等键（可选）
 */
public record PublishArtifactCommand(
    String teamId,
    String taskId,
    String rootTaskId,
    String workspaceId,
    String sourcePath,
    String artifactId,
    String artifactName,
    String description,
    String note,
    String visibility,
    String publishedByMemberId,
    String activationId,
    String idempotencyKey) {}

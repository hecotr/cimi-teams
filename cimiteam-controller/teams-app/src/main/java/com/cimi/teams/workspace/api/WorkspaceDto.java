package com.cimi.teams.workspace.api;

import java.time.LocalDateTime;

/**
 * Workspace 摘要与详情 DTO（对外公开契约）。
 *
 * @param id Workspace ID（{@code ws_workspace.id}）
 * @param type Workspace 类型（{@code TEAM} / {@code TASK}）
 * @param teamId 所属团队 ID
 * @param taskId 根任务 ID（{@code TASK} 类型必填，{@code TEAM} 类型为 {@code null}）
 * @param rootPath 共享文件系统相对根路径
 * @param status 状态（{@code ACTIVE} / {@code ARCHIVED}）
 * @param archivedAt 归档时间
 * @param createTime 创建时间（北京时间）
 */
public record WorkspaceDto(
    String id,
    String type,
    String teamId,
    String taskId,
    String rootPath,
    String status,
    LocalDateTime archivedAt,
    LocalDateTime createTime) {}

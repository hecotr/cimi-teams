package com.cimi.teams.workspace.adapter;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 发布产物版本请求体（{@code POST /api/v1/tasks/{id}/artifacts:publish}）。
 *
 * @param workspaceId 来源 Workspace ID
 * @param sourcePath 来源文件在 Workspace 内的相对路径
 * @param artifactName 产物名称（新建产物时必填）
 * @param artifactId 已有产物 ID（可选，续发新版本时填写）
 * @param description 产物描述（可选）
 * @param note 本次版本说明（可选）
 * @param visibility 可见范围（{@code TASK_MEMBERS} / {@code TEAM}，默认 {@code TEAM}）
 * @param teamId 所属团队 ID（可选，默认取 Workspace 所属团队）
 * @param rootTaskId 根任务 ID（可选，默认取 Workspace 或当前任务 ID）
 */
public record PublishArtifactRequest(
    @NotBlank(message = "workspaceId 不能为空") String workspaceId,
    @NotBlank(message = "sourcePath 不能为空") @Size(max = 1024, message = "sourcePath 长度不能超过 1024")
        String sourcePath,
    @Size(max = 256, message = "artifactName 长度不能超过 256") String artifactName,
    String artifactId,
    String description,
    String note,
    String visibility,
    String teamId,
    String rootTaskId) {}

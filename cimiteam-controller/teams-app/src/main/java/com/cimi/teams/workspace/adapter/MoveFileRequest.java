package com.cimi.teams.workspace.adapter;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 重命名或移动 Workspace 文件请求体（{@code POST /api/v1/workspaces/{id}/files:move}）。
 *
 * @param fromPath 源相对路径
 * @param toPath 目标相对路径
 */
public record MoveFileRequest(
    @NotBlank(message = "fromPath 不能为空") @Size(max = 1024, message = "路径长度不能超过 1024")
        String fromPath,
    @NotBlank(message = "toPath 不能为空") @Size(max = 1024, message = "路径长度不能超过 1024")
        String toPath) {}

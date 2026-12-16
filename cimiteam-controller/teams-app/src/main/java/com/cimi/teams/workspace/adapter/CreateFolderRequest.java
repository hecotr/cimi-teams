package com.cimi.teams.workspace.adapter;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 新建 Workspace 目录请求体（{@code POST /api/v1/workspaces/{id}/folders}）。
 *
 * @param path 目录相对路径
 */
public record CreateFolderRequest(
    @NotBlank(message = "path 不能为空") @Size(max = 1024, message = "路径长度不能超过 1024") String path) {}

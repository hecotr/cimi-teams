package com.cimi.teams.workspace.adapter;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 申请 Workspace 文件锁请求体（{@code POST /api/v1/workspaces/{id}/locks}）。
 *
 * @param path 文件相对路径
 * @param ttlSeconds 租约时长（秒，可选，默认 300，范围 10~1800）
 */
public record AcquireFileLockRequest(
    @NotBlank(message = "path 不能为空") @Size(max = 1024, message = "路径长度不能超过 1024") String path,
    @Min(value = 10, message = "租约时长不能小于 10 秒") @Max(value = 1800, message = "租约时长不能超过 1800 秒")
        Integer ttlSeconds) {}

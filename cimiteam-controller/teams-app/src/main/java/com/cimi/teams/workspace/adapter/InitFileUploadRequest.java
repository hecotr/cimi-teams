package com.cimi.teams.workspace.adapter;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 申请预签名上传请求体（{@code POST /api/v1/files:initUpload}）。
 *
 * @param scopeType 权限归属范围类型（{@code MESSAGE} / {@code TEAM} / {@code TASK}）
 * @param scopeId 权限归属范围 ID
 * @param workspaceId 可选关联 Workspace ID
 * @param relPath 可选 Workspace 内相对路径
 * @param name 文件名
 * @param sizeBytes 文件大小（字节）
 * @param mimeType MIME 类型
 * @param sha256 客户端预计算的 SHA-256（可选）
 */
public record InitFileUploadRequest(
    @NotBlank(message = "scopeType 不能为空") String scopeType,
    @NotBlank(message = "scopeId 不能为空") String scopeId,
    String workspaceId,
    String relPath,
    @NotBlank(message = "name 不能为空") @Size(max = 256, message = "文件名不能超过 256 字符") String name,
    @Min(value = 0, message = "文件大小不能为负数") long sizeBytes,
    @Size(max = 128, message = "mimeType 不能超过 128 字符") String mimeType,
    @Size(max = 64, message = "sha256 不能超过 64 字符") String sha256) {}

package com.cimi.teams.workspace.application;

/**
 * 初始化预签名文件上传命令（{@code phase1-api.md §10.1}，FA-004）。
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
public record InitFileUploadCommand(
    String scopeType,
    String scopeId,
    String workspaceId,
    String relPath,
    String name,
    long sizeBytes,
    String mimeType,
    String sha256) {}

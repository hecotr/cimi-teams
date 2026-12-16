package com.cimi.teams.workspace.api;

/**
 * 登记文件元数据命令（跨模块或内部上传流程共用）。
 *
 * @param workspaceId 所属 Workspace ID（独立消息附件可为空）
 * @param relPath Workspace 内相对路径（当 {@code workspaceId} 非空时必填）
 * @param fileServiceId 文件管理服务文件引用 ID（为空时自动生成）
 * @param name 文件名
 * @param sizeBytes 文件大小（字节）
 * @param mimeType MIME 类型
 * @param sha256 SHA-256 摘要（可选）
 * @param scopeType 权限归属范围类型（{@code MESSAGE} / {@code TEAM} / {@code TASK}）
 * @param scopeId 权限归属范围 ID
 * @param operatorId 操作者 ID
 */
public record RegisterFileCommand(
    String workspaceId,
    String relPath,
    String fileServiceId,
    String name,
    long sizeBytes,
    String mimeType,
    String sha256,
    String scopeType,
    String scopeId,
    String operatorId) {}

package com.cimi.teams.workspace.api;

import java.time.LocalDateTime;

/**
 * 文件元数据 DTO（对外公开契约，覆盖 {@code phase1-api.md §1 FileRef} 与 Workspace 文件条目）。
 *
 * @param id 文件 ID（{@code ws_file.id}）
 * @param workspaceId 所属 Workspace ID（独立消息附件可为 {@code null}）
 * @param relPath Workspace 内规范化相对路径
 * @param isDir 是否为目录
 * @param fileServiceId 文件管理服务中的文件引用 ID
 * @param name 文件或目录名
 * @param sizeBytes 文件大小（字节）
 * @param mimeType MIME 类型
 * @param sha256 SHA-256 摘要
 * @param scopeType 权限归属范围类型（{@code MESSAGE} / {@code TEAM} / {@code TASK}）
 * @param scopeId 权限归属范围 ID
 * @param status 状态（{@code UPLOADING} / {@code READY} / {@code FAILED}）
 * @param uploadedBy 上传人 ID
 * @param createTime 创建时间（北京时间）
 * @param updateTime 更新时间（北京时间）
 */
public record WorkspaceFileDto(
    String id,
    String workspaceId,
    String relPath,
    boolean isDir,
    String fileServiceId,
    String name,
    long sizeBytes,
    String mimeType,
    String sha256,
    String scopeType,
    String scopeId,
    String status,
    String uploadedBy,
    LocalDateTime createTime,
    LocalDateTime updateTime) {}

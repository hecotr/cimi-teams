package com.cimi.teams.workspace.api;

import java.time.LocalDateTime;

/**
 * 产物版本 DTO（{@code phase1-api.md §1 ArtifactVersion}，R30）。
 *
 * @param id 产物版本 ID（{@code ws_artifact_version.id}）
 * @param artifactId 所属产物 ID
 * @param versionNo 递增版本号（从 1 开始）
 * @param sourcePath 来源 Workspace 相对路径
 * @param fileServiceId 文件管理服务文件引用 ID
 * @param contentHash 内容 SHA-256 哈希
 * @param sizeBytes 文件大小（字节）
 * @param mimeType MIME 类型
 * @param note 版本说明
 * @param status 验收状态（{@code PUBLISHED} / {@code ACCEPTED} / {@code REJECTED}）
 * @param publishedByMemberId 发布者成员 ID
 * @param activationId 发布时关联的 Activation ID（可选）
 * @param createTime 发布时间（北京时间）
 */
public record ArtifactVersionDto(
    String id,
    String artifactId,
    int versionNo,
    String sourcePath,
    String fileServiceId,
    String contentHash,
    long sizeBytes,
    String mimeType,
    String note,
    String status,
    String publishedByMemberId,
    String activationId,
    LocalDateTime createTime) {}

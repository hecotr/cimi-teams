package com.cimi.teams.workspace.api;

import java.time.LocalDateTime;

/**
 * 文件锁 DTO（{@code phase1-db-schema.md §13.4}，FA-005）。
 *
 * @param id 锁 ID（{@code ws_file_lock.id}）
 * @param workspaceId 所属 Workspace ID
 * @param relPath 被锁定的规范化相对路径
 * @param holderMemberId 持有者成员 ID
 * @param activationId 关联的 Agent Activation ID（真人持锁时为空）
 * @param fencingToken 单调递增的 fencing token
 * @param expiresAt 租约到期时间（北京时间）
 * @param status 锁状态（{@code HELD} / {@code RELEASED} / {@code EXPIRED} / {@code FORCE_RELEASED}）
 * @param releasedAt 释放时间
 * @param releasedBy 释放人（强制释放时为管理员 ID）
 * @param createTime 创建时间
 */
public record FileLockDto(
    String id,
    String workspaceId,
    String relPath,
    String holderMemberId,
    String activationId,
    long fencingToken,
    LocalDateTime expiresAt,
    String status,
    LocalDateTime releasedAt,
    String releasedBy,
    LocalDateTime createTime) {}

package com.cimi.teams.im.api;

import java.time.LocalDateTime;

/**
 * 会话成员 DTO（含 {@code joinedSeq}，R11）。
 *
 * @param id 记录 ID
 * @param conversationId 会话 ID
 * @param teamMemberId 团队成员 ID
 * @param memberType 成员类型（{@code HUMAN} / {@code AGENT}）
 * @param userId 真人用户 ID（Agent 为 {@code null}）
 * @param status 成员状态（{@code ACTIVE} / {@code REMOVED}）
 * @param joinedAt 加入时间
 * @param joinedSeq 加入/重入时的会话序号（R11 / R14）
 * @param removedAt 移出时间
 * @param pinned 是否置顶
 * @param muted 是否免打扰
 * @param presenceStatus 在线状态（{@code ONLINE} / {@code AWAY} / {@code OFFLINE}）
 * @param agentStatus Agent 执行状态（{@code IDLE} 等）
 */
public record ConversationMemberDto(
    String id,
    String conversationId,
    String teamMemberId,
    String memberType,
    String userId,
    String status,
    LocalDateTime joinedAt,
    long joinedSeq,
    LocalDateTime removedAt,
    boolean pinned,
    boolean muted,
    String presenceStatus,
    String agentStatus) {}

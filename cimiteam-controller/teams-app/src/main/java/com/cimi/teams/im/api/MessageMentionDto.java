package com.cimi.teams.im.api;

/**
 * 结构化 @ 提及条目 DTO（含消息序号 {@code seq}，R8）。
 *
 * @param id 记录 ID
 * @param messageId 消息 ID
 * @param conversationId 会话 ID
 * @param seq 对应消息在会话内的序号（R8）
 * @param targetType 提及目标类型（{@code MEMBER} / {@code LEADER} / {@code ALL_HUMANS}）
 * @param targetMemberId 目标成员 ID
 * @param targetUserId 目标真人用户 ID
 */
public record MessageMentionDto(
    String id,
    String messageId,
    String conversationId,
    long seq,
    String targetType,
    String targetMemberId,
    String targetUserId) {}

package com.cimi.teams.im.api;

import java.time.LocalDateTime;

/**
 * 会话摘要与详情 DTO（对外公开契约）。
 *
 * @param id 会话 ID
 * @param teamId 所属团队 ID
 * @param teamSessionId 所属协作会话 ID
 * @param type 会话类型（{@code TEAM_CHANNEL} / {@code TASK_THREAD}）
 * @param name 会话名称
 * @param description 会话描述
 * @param defaultChannel 是否为团队默认群组
 * @param status 状态（{@code ACTIVE} / {@code ARCHIVED}）
 * @param responseMode 会话级响应模式（{@code LEADER_MANAGED} / {@code MENTION_ONLY} / {@code
 *     HUMAN_DISCUSSION}）
 * @param agentsCanRead 人工讨论期消息是否允许后续 Agent 读取
 * @param historyVisibility 历史可见性（{@code ALL} / {@code SINCE_JOIN}）
 * @param lastSeq 当前最大消息序号
 * @param lastMessageId 最后一条消息 ID
 * @param lastMessageAt 最后一条消息时间
 * @param lastMessagePreview 最后一条消息摘要
 * @param archivedAt 归档时间
 * @param version 乐观锁版本号
 * @param unreadCount 当前用户未读数（上限 99）
 * @param unreadOverflow 当前用户未读数是否超过 99
 * @param mentionUnreadCount 当前用户 @我 未读数（上限 99）
 * @param mentionUnreadOverflow 当前用户 @我 未读数是否超过 99
 */
public record ConversationDto(
    String id,
    String teamId,
    String teamSessionId,
    String type,
    String name,
    String description,
    boolean defaultChannel,
    String status,
    String responseMode,
    boolean agentsCanRead,
    String historyVisibility,
    long lastSeq,
    String lastMessageId,
    LocalDateTime lastMessageAt,
    String lastMessagePreview,
    LocalDateTime archivedAt,
    Integer version,
    int unreadCount,
    boolean unreadOverflow,
    int mentionUnreadCount,
    boolean mentionUnreadOverflow) {}

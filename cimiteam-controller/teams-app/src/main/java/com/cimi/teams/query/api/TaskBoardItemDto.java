package com.cimi.teams.query.api;

import java.time.LocalDateTime;

/**
 * 团队任务看板卡片摘要 DTO（TW-002）。
 *
 * @param taskId 任务 ID
 * @param title 任务标题
 * @param status 任务状态
 * @param priority 优先级
 * @param assigneeMemberId 当前执行者成员 ID
 * @param paused 是否暂停
 * @param blockedReason 阻塞原因
 * @param dueAt 截止时间
 * @param updateTime 最后更新时间
 */
public record TaskBoardItemDto(
    String taskId,
    String title,
    String status,
    String priority,
    String assigneeMemberId,
    boolean paused,
    String blockedReason,
    LocalDateTime dueAt,
    LocalDateTime updateTime) {}

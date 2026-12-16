package com.cimi.teams.search.api;

import java.time.LocalDateTime;

/**
 * 团队任务搜索命中条目 DTO（SR-003）。
 *
 * @param taskId 任务主键 ID
 * @param teamId 所属团队 ID
 * @param rootId 根任务 ID
 * @param title 任务标题
 * @param description 任务描述
 * @param status 任务状态
 * @param priority 任务优先级
 * @param assigneeMemberId 当前执行者成员 ID
 * @param paused 是否已暂停
 * @param conversationId 关联任务会话 ID
 * @param updateTime 最后更新时间（北京时间）
 */
public record TaskSearchItemDto(
    String taskId,
    String teamId,
    String rootId,
    String title,
    String description,
    String status,
    String priority,
    String assigneeMemberId,
    boolean paused,
    String conversationId,
    LocalDateTime updateTime) {}

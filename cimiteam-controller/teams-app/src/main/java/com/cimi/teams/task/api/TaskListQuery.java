package com.cimi.teams.task.api;

/**
 * 任务列表筛选查询条件（TK-006）。
 *
 * @param teamId 团队 ID（可选）
 * @param rootOnly 是否仅查询根任务（可选）
 * @param status 任务状态（可选）
 * @param assigneeMemberId 执行者成员 ID（可选）
 * @param priority 优先级（可选）
 * @param archived 是否已归档（可选，默认 {@code false}）
 * @param keyword 标题关键词（可选）
 * @param sort 排序字段（{@code dueAt} / {@code updatedAt} / {@code priority}）
 */
public record TaskListQuery(
    String teamId,
    Boolean rootOnly,
    String status,
    String assigneeMemberId,
    String priority,
    Boolean archived,
    String keyword,
    String sort) {}

package com.cimi.teams.task.adapter;

import java.time.LocalDateTime;

/**
 * 编辑任务请求体（{@code PATCH /api/v1/tasks/{id}}）。
 *
 * @param title 新标题
 * @param description 新描述
 * @param completionCriteria 新完成条件
 * @param priority 新优先级
 * @param dueAt 新截止时间
 * @param expectedVersion 乐观锁期望版本
 */
public record UpdateTaskRequest(
    String title,
    String description,
    String completionCriteria,
    String priority,
    LocalDateTime dueAt,
    Integer expectedVersion,
    String coordination) {}

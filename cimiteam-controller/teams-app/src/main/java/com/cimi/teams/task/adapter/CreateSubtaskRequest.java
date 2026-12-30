package com.cimi.teams.task.adapter;

import jakarta.validation.constraints.NotBlank;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 新建子任务请求体（{@code POST /api/v1/tasks/{id}/subtasks}）。
 *
 * @param title 子任务标题
 * @param description 子任务描述
 * @param completionCriteria 完成条件
 * @param assigneeMemberId 执行者成员 ID
 * @param acceptorMemberId 验收人成员 ID
 * @param acceptanceMode 验收方式
 * @param priority 优先级
 * @param dueAt 截止时间
 * @param dependsOn 前置依赖任务 ID 列表
 */
public record CreateSubtaskRequest(
    @NotBlank(message = "title 不能为空") String title,
    String description,
    String completionCriteria,
    String assigneeMemberId,
    String acceptorMemberId,
    String acceptanceMode,
    String priority,
    LocalDateTime dueAt,
    List<String> dependsOn,
    String coordination) {}

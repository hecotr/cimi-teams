package com.cimi.teams.task.adapter;

import jakarta.validation.constraints.NotBlank;
import java.time.LocalDateTime;

/**
 * 新建根任务请求体（{@code POST /api/v1/tasks}）。
 *
 * @param teamId 所属团队 ID
 * @param teamSessionId 所属协作会话 ID（可选）
 * @param title 任务标题
 * @param description 任务描述
 * @param completionCriteria 完成条件
 * @param businessOwnerMemberId 业务负责人成员 ID
 * @param assigneeMemberId 初始执行者成员 ID
 * @param acceptorMemberId 验收人成员 ID
 * @param acceptanceMode 验收方式（{@code SELF} / {@code MANUAL}）
 * @param priority 优先级
 * @param dueAt 截止时间
 * @param autoStart 是否创建后自动启动
 */
public record CreateTaskRequest(
    @NotBlank(message = "teamId 不能为空") String teamId,
    String teamSessionId,
    @NotBlank(message = "title 不能为空") String title,
    String description,
    String completionCriteria,
    String businessOwnerMemberId,
    String assigneeMemberId,
    String acceptorMemberId,
    String acceptanceMode,
    String priority,
    LocalDateTime dueAt,
    Boolean autoStart,
    String participationMode) {}

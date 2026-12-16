package com.cimi.teams.approval.api;

import java.time.LocalDateTime;

/**
 * 创建统一真人待办命令（TD-001 / TD-020 / AG-065）。
 *
 * @param kind 待办类型（{@code PERMISSION_APPROVAL}/{@code TASK_ACCEPTANCE}/{@code
 *     GUARD_CONTINUE}/{@code CLARIFICATION}/{@code GENERAL_APPROVAL}，兼容 API 别名）
 * @param title 待办标题（非空，≤ 256 字符）
 * @param contentJson 待办结构化详情 JSON（可选，为空时默认 {@code "{}"}）
 * @param teamId 所属团队 ID（必填）
 * @param teamSessionId 可选所属协作会话 ID
 * @param taskId 可选关联任务 ID
 * @param targetType 可选决定针对的对象类型（{@code TASK}/{@code ACCEPTANCE_RECORD}/{@code
 *     PERMISSION_DECISION}/{@code GUARD_EVENT}）
 * @param targetId 可选决定针对的对象 ID
 * @param targetVersion 可选发起时目标对象版本号
 * @param requestedByMemberId 可选发起者成员 ID
 * @param activationId 可选关联的 Agent Activation ID
 * @param assigneeUserId 处理人用户 ID（必填）
 * @param escalateToUserId 可选逾期升级人用户 ID（为空时自动回退至团队负责人）
 * @param dueAt 可选截止时间（北京时间，为空时默认当前时间 +24 小时）
 * @param cardMessageId 可选群聊卡片消息 ID
 * @param operatorId 可选创建人操作者 ID（为空时回退至 {@code requestedByMemberId} 或 {@code system}）
 */
public record CreateHumanTodoCommand(
    String kind,
    String title,
    String contentJson,
    String teamId,
    String teamSessionId,
    String taskId,
    String targetType,
    String targetId,
    Integer targetVersion,
    String requestedByMemberId,
    String activationId,
    String assigneeUserId,
    String escalateToUserId,
    LocalDateTime dueAt,
    String cardMessageId,
    String operatorId) {}

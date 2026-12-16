package com.cimi.teams.approval.api;

import java.time.LocalDateTime;

/**
 * 真人待办 DTO（{@code phase1-api.md §1 Todo}，R29 / R30）。
 *
 * @param id 待办主键 ID
 * @param kind 待办类型（{@code PERMISSION_APPROVAL}/{@code TASK_ACCEPTANCE}/{@code
 *     GUARD_CONTINUE}/{@code CLARIFICATION}/{@code GENERAL_APPROVAL}）
 * @param title 待办标题
 * @param contentJson 结构化详情 JSON
 * @param teamId 所属团队 ID
 * @param teamSessionId 所属协作会话 ID
 * @param taskId 关联任务 ID
 * @param targetType 决定针对的对象类型
 * @param targetId 决定针对的对象 ID
 * @param targetVersion 发起时目标对象版本
 * @param requestedByMemberId 发起者成员 ID
 * @param activationId 关联 Activation ID
 * @param assigneeUserId 处理人用户 ID
 * @param escalateToUserId 升级人用户 ID
 * @param dueAt 截止时间（北京时间）
 * @param overdue 是否已逾期
 * @param escalatedAt 逾期升级时间（北京时间）
 * @param status 状态（{@code OPEN}/{@code DECIDED}/{@code EXPIRED}/{@code VOIDED}）
 * @param decision 决定取值
 * @param decisionComment 意见或答复内容
 * @param decidedBy 决定人用户 ID
 * @param decidedAt 决定时间（北京时间）
 * @param decidedVia 处理入口
 * @param voidReason 作废原因（如 {@code ACTIVATION_ENDED}，R21）
 * @param cardMessageId 群聊卡片消息 ID
 * @param readAt 已读时间
 * @param version 乐观锁版本号
 * @param createTime 创建时间（北京时间）
 */
public record HumanTodoDto(
    String id,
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
    boolean overdue,
    LocalDateTime escalatedAt,
    String status,
    String decision,
    String decisionComment,
    String decidedBy,
    LocalDateTime decidedAt,
    String decidedVia,
    String voidReason,
    String cardMessageId,
    LocalDateTime readAt,
    Integer version,
    LocalDateTime createTime) {}

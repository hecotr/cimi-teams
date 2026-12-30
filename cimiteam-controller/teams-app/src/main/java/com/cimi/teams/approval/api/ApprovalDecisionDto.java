package com.cimi.teams.approval.api;

import java.time.LocalDateTime;

/**
 * 审批决定审计记录 DTO（TD-023）。
 *
 * @param id 决定记录主键 ID
 * @param todoId 关联待办 ID
 * @param teamId 所属团队 ID
 * @param taskId 关联任务 ID
 * @param todoKind 待办类型
 * @param decision 决定取值
 * @param comment 意见或答复内容
 * @param decidedBy 决定人用户 ID
 * @param decidedVia 处理入口
 * @param decidedAt 决定时间（北京时间）
 * @param rememberInSession 是否记住为会话级权限规则
 * @param patternHint 规则匹配模式提示
 */
public record ApprovalDecisionDto(
    String id,
    String todoId,
    String teamId,
    String taskId,
    String todoKind,
    String decision,
    String comment,
    String decidedBy,
    String decidedVia,
    LocalDateTime decidedAt,
    boolean rememberInSession,
    String patternHint) {}

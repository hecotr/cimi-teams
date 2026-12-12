package com.cimi.teams.approval.adapter;

import java.time.LocalDateTime;

/**
 * 在任务下发起人工审批请求体（{@code POST /api/v1/tasks/{id}/approvals}，TD-020）。
 *
 * @param teamId 所属团队 ID（必填）
 * @param teamSessionId 可选所属协作会话 ID
 * @param assigneeUserId 审批人用户 ID（必填）
 * @param escalateToUserId 可选逾期升级人用户 ID
 * @param title 审批标题（必填）
 * @param action 审批动作描述
 * @param scope 审批作用范围
 * @param reason 发起理由
 * @param dueAt 可选截止时间
 */
public record CreateTaskApprovalRequest(
    String teamId,
    String teamSessionId,
    String assigneeUserId,
    String escalateToUserId,
    String title,
    String action,
    String scope,
    String reason,
    LocalDateTime dueAt) {}

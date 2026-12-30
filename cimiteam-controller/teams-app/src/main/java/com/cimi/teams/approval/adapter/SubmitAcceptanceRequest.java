package com.cimi.teams.approval.adapter;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 提交任务成果验收请求体（{@code POST /api/v1/tasks/{id}/acceptance-records}，TD-030 / TD-033）。
 *
 * @param teamId 所属团队 ID（必填）
 * @param teamSessionId 可选所属协作会话 ID
 * @param taskTitle 可选任务标题
 * @param method 验收方式（{@code MANUAL}/{@code SELF}，默认 {@code MANUAL}）
 * @param purpose 验收目的（默认 {@code DELIVERY}）
 * @param round 可选返工轮次
 * @param artifactVersionIds 绑定的产物版本 ID 列表（必填）
 * @param submittedByMemberId 可选提交者成员 ID（为空时回退当前用户 ID）
 * @param submitNote 提交说明
 * @param acceptorUserId 验收人用户 ID（{@code MANUAL} 模式必填）
 * @param escalateToUserId 可选逾期升级人用户 ID
 * @param dueAt 可选验收截止时间
 */
public record SubmitAcceptanceRequest(
    String teamId,
    String teamSessionId,
    String taskTitle,
    String method,
    String purpose,
    Integer round,
    List<String> artifactVersionIds,
    String submittedByMemberId,
    String submitNote,
    String acceptorUserId,
    String escalateToUserId,
    LocalDateTime dueAt) {}

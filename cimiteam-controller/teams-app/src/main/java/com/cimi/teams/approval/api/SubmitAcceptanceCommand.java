package com.cimi.teams.approval.api;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 提交任务成果验收命令（严格绑定产物版本，TD-030 / TD-033 / TD-034 / TD-035）。
 *
 * @param teamId 所属团队 ID（必填）
 * @param teamSessionId 可选所属协作会话 ID
 * @param taskId 所属任务 ID（必填）
 * @param taskTitle 可选任务标题（用于生成验收待办标题）
 * @param method 验收方式（{@code MANUAL} 或 {@code SELF}，为空时默认 {@code MANUAL}）
 * @param purpose 验收目的（为空时默认 {@code DELIVERY}）
 * @param round 可选返工轮次（为空时自动按当前任务最大轮次 + 1 递增）
 * @param artifactVersionIds 绑定的产物版本 ID 列表（必填，至少包含一个有效产物版本）
 * @param submittedByMemberId 提交者成员 ID（必填）
 * @param submitNote 提交说明
 * @param acceptorUserId 验收人用户 ID（{@code MANUAL} 模式必填）
 * @param escalateToUserId 可选逾期升级人用户 ID
 * @param dueAt 可选验收截止时间
 * @param operatorId 操作者 ID
 */
public record SubmitAcceptanceCommand(
    String teamId,
    String teamSessionId,
    String taskId,
    String taskTitle,
    String method,
    String purpose,
    Integer round,
    List<String> artifactVersionIds,
    String submittedByMemberId,
    String submitNote,
    String acceptorUserId,
    String escalateToUserId,
    LocalDateTime dueAt,
    String operatorId) {}

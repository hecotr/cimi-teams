package com.cimi.teams.budget.api;

/**
 * 消耗记账命令（对应 {@code bg_usage_ledger}，BG-003 / R7）。
 *
 * @param teamId 所属团队 ID（必填）
 * @param teamSessionId 所属协作会话 ID（可选）
 * @param taskId 关联任务 ID（可选）
 * @param rootTaskId 根任务 ID（可选，用于任务树维度汇总）
 * @param teamMemberId 触发消耗的团队成员 ID（可选）
 * @param activationId 关联 Activation ID（可选，R7：索引降为普通索引，防重由 CompleteTurn CAS 保障）
 * @param kind 记账类型（{@code TURN}/{@code SUMMARY}，必填）
 * @param model 模型标识（可选）
 * @param inputTokens 输入 Token 数（必须大于等于 0）
 * @param cachedTokens 命中缓存的输入 Token 数，已计入输入用量
 * @param outputTokens 输出 Token 数（必须大于等于 0）
 * @param durationMs 总耗时（毫秒，可选，非负）
 * @param activeExecMs 不含人工/事件等待的活跃执行时长（毫秒，可选，非负，R7 冗余落账字段）
 */
public record RecordUsageCommand(
    String teamId,
    String teamSessionId,
    String taskId,
    String rootTaskId,
    String teamMemberId,
    String activationId,
    String kind,
    String model,
    long inputTokens,
    long outputTokens,
    long cachedTokens,
    Long durationMs,
    Long activeExecMs) {}

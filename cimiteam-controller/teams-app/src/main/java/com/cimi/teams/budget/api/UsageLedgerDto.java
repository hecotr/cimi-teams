package com.cimi.teams.budget.api;

import java.time.LocalDateTime;

/**
 * 用量账本明细数据传输对象（对应 {@code bg_usage_ledger}，BG-003 / R7）。
 *
 * @param id 账本主键 ID
 * @param teamId 所属团队 ID
 * @param teamSessionId 所属协作会话 ID
 * @param taskId 关联任务 ID
 * @param rootTaskId 根任务 ID
 * @param teamMemberId 团队成员 ID
 * @param activationId 关联 Activation ID
 * @param kind 记账类型（{@code TURN}/{@code SUMMARY}）
 * @param model 模型标识
 * @param inputTokens 输入 Token 数
 * @param cachedTokens 命中缓存的输入 Token 数，已计入输入用量
 * @param outputTokens 输出 Token 数
 * @param totalTokens 总 Token 数（{@code inputTokens + outputTokens}）
 * @param durationMs 总耗时（毫秒）
 * @param activeExecMs 活跃执行时长（毫秒，R7）
 * @param createTime 记账时间（北京时间）
 */
public record UsageLedgerDto(
    String id,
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
    long totalTokens,
    Long durationMs,
    Long activeExecMs,
    LocalDateTime createTime) {}

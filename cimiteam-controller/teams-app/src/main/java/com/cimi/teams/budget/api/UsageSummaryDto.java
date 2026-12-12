package com.cimi.teams.budget.api;

/**
 * 用量汇总数据传输对象（支持按团队或按根任务维度汇总，BG-004 / R7）。
 *
 * @param scopeType 汇总维度（{@code TEAM} 或 {@code TASK}）
 * @param scopeId 汇总实体 ID（团队 ID 或根任务 ID）
 * @param recordCount 账本总记录数
 * @param turnCount {@code TURN} 类型记录数
 * @param summaryCount {@code SUMMARY} 类型记录数
 * @param totalInputTokens 累计输入 Token 数
 * @param totalOutputTokens 累计输出 Token 数
 * @param totalTokens 累计总 Token 数
 * @param totalDurationMs 累计总耗时（毫秒）
 * @param totalActiveExecMs 累计活跃执行时长（毫秒，不含人工/事件等待，R7）
 */
public record UsageSummaryDto(
    String scopeType,
    String scopeId,
    long recordCount,
    long turnCount,
    long summaryCount,
    long totalInputTokens,
    long totalOutputTokens,
    long totalTokens,
    long totalDurationMs,
    long totalActiveExecMs) {}

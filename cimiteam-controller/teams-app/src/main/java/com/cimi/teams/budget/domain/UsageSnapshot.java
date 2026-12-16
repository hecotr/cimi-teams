package com.cimi.teams.budget.domain;

/**
 * 领域层轻量用量快照，用于在纯 Java 领域服务中执行汇总计算（无持久化实体耦合）。
 *
 * @param kind 记账类型
 * @param inputTokens 输入 Token 数
 * @param outputTokens 输出 Token 数
 * @param durationMs 总耗时（毫秒，可空）
 * @param activeExecMs 活跃执行时长（毫秒，可空，R7）
 */
public record UsageSnapshot(
    UsageKind kind, long inputTokens, long outputTokens, Long durationMs, Long activeExecMs) {}

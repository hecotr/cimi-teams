package com.cimi.teams.ops.api;

import java.time.LocalDateTime;

/**
 * 运维健康摘要 DTO（OPS-011 / OPS-012）。
 *
 * @param status 综合健康状态（{@code HEALTHY} / {@code DEGRADED}）
 * @param newDeadLetterCount 待处理（{@code NEW}）死信数量
 * @param resolvedDeadLetterCount 已解决/已重放死信数量
 * @param ignoredDeadLetterCount 已忽略死信数量
 * @param totalDeadLetterCount 死信总数量
 * @param checkedAt 检查时间（北京时间）
 */
public record OpsHealthSummaryDto(
    String status,
    long newDeadLetterCount,
    long resolvedDeadLetterCount,
    long ignoredDeadLetterCount,
    long totalDeadLetterCount,
    LocalDateTime checkedAt) {}

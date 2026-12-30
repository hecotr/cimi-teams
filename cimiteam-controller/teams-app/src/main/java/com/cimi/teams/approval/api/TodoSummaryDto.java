package com.cimi.teams.approval.api;

import java.util.Map;

/**
 * 个人待办数量汇总 DTO（{@code phase1-api.md §9 GET /me/todos/summary}，PW-001）。
 *
 * @param open 当前待处理（{@code OPEN}）总数
 * @param overdue 当前已逾期总数
 * @param byKind 按待办类型分组的 {@code OPEN} 数量映射
 */
public record TodoSummaryDto(long open, long overdue, Map<String, Long> byKind) {}

package com.cimi.teams.context.api;

import java.util.List;

/**
 * 会话上下文聚合视图，组合会话最新有效摘要与该会话作用域下的上下文条目（CX-001 / CX-002）。
 *
 * @param conversationId 会话 ID
 * @param latestSummary 最新有效分段摘要（无摘要时为 {@code null}）
 * @param items 会话作用域下的共享上下文条目列表（按创建时间倒序）
 */
public record ConversationContextDto(
    String conversationId, ContextSummaryDto latestSummary, List<ContextItemDto> items) {}

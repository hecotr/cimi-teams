package com.cimi.teams.definition.api;

/**
 * 消息路由与响应策略对外 DTO（CD-005）。
 *
 * @param explicitMentionEnabled 是否开启结构化显式 {@code @} 唤醒
 * @param leaderDefaultForHumanEnabled 是否在无显式 {@code @} 时仅对真人消息启用 Leader 默认响应（R26）
 * @param fastAskDegradedToNormal 一期是否将 {@code FAST_ASK} 降级按 {@code NORMAL} 处理（R28）
 */
public record RoutingPolicyDto(
    boolean explicitMentionEnabled,
    boolean leaderDefaultForHumanEnabled,
    boolean fastAskDegradedToNormal) {}

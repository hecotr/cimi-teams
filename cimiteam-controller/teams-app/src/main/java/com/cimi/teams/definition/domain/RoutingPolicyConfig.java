package com.cimi.teams.definition.domain;

/**
 * 消息路由与响应策略配置值对象（CD-005）。
 *
 * <p>纯 Java 不可变记录，供 {@code router} 模块读取确定性路由开关。
 *
 * @param explicitMentionEnabled 是否启用结构化显式 {@code @} 触发 Agent 唤醒
 * @param leaderDefaultForHumanEnabled 是否在无显式 {@code @} 时仅对真人消息启用 Leader 默认响应（R26）
 * @param fastAskDegradedToNormal 一期是否将 {@code FAST_ASK} 交互意图降级按 {@code NORMAL} 路由处理（R28）
 */
public record RoutingPolicyConfig(
    boolean explicitMentionEnabled,
    boolean leaderDefaultForHumanEnabled,
    boolean fastAskDegradedToNormal) {

  /**
   * 返回一期内置默认路由策略：开启显式 {@code @}、开启真人消息 Leader 默认响应、开启 {@code FAST_ASK} 降级。
   *
   * @return 默认路由策略配置
   */
  public static RoutingPolicyConfig defaultPhase1() {
    return new RoutingPolicyConfig(true, true, true);
  }
}

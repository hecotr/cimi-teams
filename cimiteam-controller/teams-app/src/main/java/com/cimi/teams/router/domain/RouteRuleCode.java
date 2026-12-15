package com.cimi.teams.router.domain;

/**
 * 确定性路由命中规则编码枚举（AG-001 / R26 / R28）。
 *
 * <p>持久化写入 {@code rt_route_decision.rule_code}。
 */
public enum RouteRuleCode {

  /** {@code interaction_mode = ASIDE} 旁白消息，Stage 0 禁止唤醒 Agent。 */
  ASIDE_SKIP,

  /** {@code agent_readable = false}，Agent 不可读消息，跳过路由（R10）。 */
  AGENT_UNREADABLE_SKIP,

  /** {@code sender_type = ASSISTANT} 或 {@code causation_type = FAST_PATH} 固定走 {@code NONE}（R28）。 */
  ASSISTANT_OR_FAST_PATH_SKIP,

  /** 命中结构化显式 {@code @} 提及（{@code MEMBER} / {@code LEADER}）。 */
  EXPLICIT_MENTION,

  /** 真人消息无显式 {@code @} 时由活跃 Agent Leader 默认响应（仅限 {@code HUMAN}，R26）。 */
  LEADER_DEFAULT,

  SMALL_TALK_SKIP,
  FAST_PROGRESS,
  FAST_MEMBERS,
  FAST_ARTIFACTS,
  FAST_SUMMARY,
  MODEL_AGENT,
  MODEL_SKIP,

  /** 一期 {@code FAST_ASK} 降级按 {@code NORMAL} 规则路由并命中唤醒目标（R28）。 */
  FAST_ASK_DEGRADED,

  /** 路由命中唤醒目标但被 Guard 防护门禁拦截。 */
  GUARD_BLOCKED,

  /** 未命中任何可唤醒的活跃 Agent 目标。 */
  NO_TARGET,
  ROUNDTABLE_TURN,
  ROUNDTABLE_WAIT,
  ROUNDTABLE_END
}

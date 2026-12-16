package com.cimi.teams.agent.domain;

/**
 * 工具权限决策来源枚举（{@code phase1-db-schema.md §5.5}，含 R21 {@link #VOIDED}）。
 *
 * <p>决策评估严格按 {@link #PLATFORM_DENY} → {@link #AGENT_POLICY} → {@link #SESSION_RULE} → {@link
 * #HUMAN} 顺序进行；超时由调度器记为 {@link #TIMEOUT}，Activation 进入终态时同事务将未决记录标为 {@link #VOIDED}。
 */
public enum PermissionDecisionSource {

  /** 平台安全硬拒绝（不可被任何策略或会话规则覆盖）。 */
  PLATFORM_DENY,

  /** 命中 Agent 定义中的 {@code tool_policy} 规则或默认策略。 */
  AGENT_POLICY,

  /** 命中当前成员会话的记住规则（{@code agt_session_permission_rule}）。 */
  SESSION_RULE,

  /** 真人审批决策（或等待真人审批中）。 */
  HUMAN,

  /** 人工审批超时，由调度器确定性拒绝。 */
  TIMEOUT,

  /** 关联 Activation 进入终态，未决权限待办自动作废（R21）。 */
  VOIDED
}

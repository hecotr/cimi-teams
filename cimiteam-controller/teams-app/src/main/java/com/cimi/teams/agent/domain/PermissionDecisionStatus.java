package com.cimi.teams.agent.domain;

/**
 * 工具权限决策票据状态枚举（{@code phase1-api.md §18.2}）。
 *
 * <p>非阻塞票据模型中，策略直接命中时返回 {@link #DECIDED}，需人工审批时立即返回 {@link #PENDING}。
 */
public enum PermissionDecisionStatus {

  /** 已有确定决策结果（自动策略、会话规则、人工审批、超时或作废）。 */
  DECIDED,

  /** 等待人工审批中（已生成真人待办票据）。 */
  PENDING
}

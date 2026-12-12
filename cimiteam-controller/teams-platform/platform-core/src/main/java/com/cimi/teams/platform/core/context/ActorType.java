package com.cimi.teams.platform.core.context;

/**
 * 请求执行主体类型枚举。
 *
 * <p>用于标识操作发起者是真人用户、Agent 成员还是平台系统自身，直接决定审计与公共字段 {@code create_by}/{@code update_by} 的取值策略。
 */
public enum ActorType {

  /** 真人用户。 */
  HUMAN,

  /** 团队中的 Agent 成员。 */
  AGENT,

  /** 平台系统内部任务或定时调度。 */
  SYSTEM
}

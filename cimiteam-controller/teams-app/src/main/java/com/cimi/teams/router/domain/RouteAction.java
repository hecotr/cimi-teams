package com.cimi.teams.router.domain;

/** 路由决策最终执行动作枚举。 */
public enum RouteAction {

  /** 不唤醒任何 Agent。 */
  NONE,

  /** 唤醒目标 Agent 列表进入 Mailbox 调度。 */
  WAKE_AGENTS
}

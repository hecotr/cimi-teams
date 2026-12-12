package com.cimi.teams.guard.domain;

/** 防护动作枚举，对应 {@code gd_guard_event.action}。 */
public enum GuardAction {

  /** 拦截本次唤醒。 */
  BLOCK,

  /** 仅告警记录，不阻断执行。 */
  WARN
}

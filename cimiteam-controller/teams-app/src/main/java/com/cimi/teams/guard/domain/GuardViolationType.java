package com.cimi.teams.guard.domain;

/**
 * 防护拦截违规类型枚举（R25 / R27 / AG-044 / BG-007）。
 *
 * <p>纯 Java 领域枚举，同时维护与 {@code gd_guard_event.rule} 列对应的持久化编码。
 */
public enum GuardViolationType {

  /** 链式唤醒深度超出上限（R25 / AG-044）。 */
  CHAIN_DEPTH_EXCEEDED("CHAIN_DEPTH", true),

  /** 两个成员间在滑动时间窗内的往返轮次超出上限（AG-044）。 */
  PING_PONG_EXCEEDED("ROUND_TRIP", true),

  /** 关联任务处于暂停或已取消状态，拒绝链式唤醒（R27）。 */
  TASK_PAUSED_OR_CANCELLED("TASK_FENCE", false),

  /** 团队并发 Agent Turn 数量达到或超过上限（BG-007）。 */
  CONCURRENCY_LIMIT_EXCEEDED("CONCURRENCY", false);

  private final String dbRuleCode;
  private final boolean requiresHumanContinueTodo;

  GuardViolationType(String dbRuleCode, boolean requiresHumanContinueTodo) {
    this.dbRuleCode = dbRuleCode;
    this.requiresHumanContinueTodo = requiresHumanContinueTodo;
  }

  /**
   * 获取写入 {@code gd_guard_event.rule} 的持久化规则编码。
   *
   * @return 数据库规则编码
   */
  public String dbRuleCode() {
    return dbRuleCode;
  }

  /**
   * 判断该类拦截是否需要为团队负责人创建 {@code GUARD_CONTINUE} 真人待办。
   *
   * @return 需要创建确认待办返回 {@code true}
   */
  public boolean requiresHumanContinueTodo() {
    return requiresHumanContinueTodo;
  }
}

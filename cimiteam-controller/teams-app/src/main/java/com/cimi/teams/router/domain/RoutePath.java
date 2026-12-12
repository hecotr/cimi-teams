package com.cimi.teams.router.domain;

/**
 * 路由执行路径枚举，对应 {@code rt_route_decision.path}（{@code phase1-db-schema.md §9.1}）。
 *
 * <p>一期仅出现 {@link #NONE} 与 {@link #SLOW}；{@link #FAST} 为二期快问路径预留。
 */
public enum RoutePath {

  /** 不执行任何 Agent 唤醒。 */
  NONE,

  /** 快问只读路径（二期启用）。 */
  FAST,

  /** 慢路径：写入 Mailbox 并由 Worker 唤醒 Agent。 */
  SLOW
}

package com.cimi.teams.agent.domain;

/**
 * 会话级已记住的权限规则值对象（对应 {@code agt_session_permission_rule} 中未撤销的有效记录）。
 *
 * @param toolKind 工具类型（如 {@code bash}、{@code edit}、{@code webfetch}）
 * @param pattern 匹配模式（命令前缀、路径前缀或通配符；为空表示该工具全部）
 * @param decision 记住的决策（{@link PermissionDecisionValue#ALLOW_ALWAYS} 或 {@link
 *     PermissionDecisionValue#REJECT_ALWAYS}）
 */
public record SessionPermissionRule(
    String toolKind, String pattern, PermissionDecisionValue decision) {

  /** 紧凑构造器：校验必填字段并标准化空白。 */
  public SessionPermissionRule {
    if (toolKind == null || toolKind.isBlank()) {
      throw new IllegalArgumentException("toolKind must not be blank");
    }
    if (decision == null || !decision.isAlways()) {
      throw new IllegalArgumentException(
          "session permission rule decision must be ALLOW_ALWAYS or REJECT_ALWAYS");
    }
    toolKind = toolKind.trim();
    pattern = (pattern == null || pattern.isBlank()) ? null : pattern.trim();
  }
}

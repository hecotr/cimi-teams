package com.cimi.teams.agent.domain;

/**
 * 单条 Agent 工具权限策略规则（{@code phase1-db-schema.md §18.2}）。
 *
 * @param tool 工具类型标识（如 {@code bash}、{@code edit}、{@code webfetch}，或通配符 {@code *}）
 * @param pattern 可选匹配模式（支持 {@code *} 通配符或前缀匹配，为空表示匹配该工具的全部调用）
 * @param decision 命中后的权限动作（{@link PermissionAction}）
 */
public record ToolPolicyRule(String tool, String pattern, PermissionAction decision) {

  /** 紧凑构造器：校验工具类型与决策动作非空。 */
  public ToolPolicyRule {
    if (tool == null || tool.isBlank()) {
      throw new IllegalArgumentException("tool must not be blank");
    }
    if (decision == null) {
      throw new IllegalArgumentException("decision must not be null");
    }
    tool = tool.trim();
    pattern = (pattern == null || pattern.isBlank()) ? null : pattern.trim();
  }
}

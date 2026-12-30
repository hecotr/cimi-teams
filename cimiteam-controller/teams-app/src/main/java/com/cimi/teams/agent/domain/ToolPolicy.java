package com.cimi.teams.agent.domain;

import java.util.List;

/**
 * Agent 工具权限策略模型（{@code phase1-db-schema.md §18.2}）。
 *
 * <p>规则列表 {@code rules} 按自上而下顺序匹配第一条命中项；无命中时回落到 {@code defaultAction}。
 *
 * @param defaultAction 未命中任何规则时的默认动作，默认 {@link PermissionAction#ASK}
 * @param rules 有序规则列表（不可变副本）
 */
public record ToolPolicy(PermissionAction defaultAction, List<ToolPolicyRule> rules) {

  /** 紧凑构造器：填充默认动作并对规则列表做不可变防御性拷贝。 */
  public ToolPolicy {
    if (defaultAction == null) {
      defaultAction = PermissionAction.ASK;
    }
    rules = rules == null ? List.of() : List.copyOf(rules);
  }

  /**
   * 返回默认策略（未配置时全部走人工审批 {@link PermissionAction#ASK}）。
   *
   * @return 默认工具权限策略
   */
  public static ToolPolicy defaultAsk() {
    return new ToolPolicy(PermissionAction.ASK, List.of());
  }
}

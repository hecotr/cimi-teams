package com.cimi.teams.router.domain;

import java.util.List;
import java.util.Objects;

/**
 * 确定性路由引擎领域决策结果值对象。
 *
 * @param action 路由动作（{@link RouteAction#NONE} / {@link RouteAction#WAKE_AGENTS}）
 * @param path 执行路径（{@link RoutePath#NONE} / {@link RoutePath#SLOW}）
 * @param ruleCode 命中规则编码
 * @param targetMemberIds 待唤醒的目标 Agent 成员 ID 列表（去重保序）
 * @param reason 可读决策理由
 */
public record RouteDecision(
    RouteAction action,
    RoutePath path,
    RouteRuleCode ruleCode,
    List<String> targetMemberIds,
    String reason) {

  /** 紧凑构造器：校验核心字段并防御性拷贝目标列表。 */
  public RouteDecision {
    Objects.requireNonNull(action, "action must not be null");
    Objects.requireNonNull(path, "path must not be null");
    Objects.requireNonNull(ruleCode, "ruleCode must not be null");
    targetMemberIds = targetMemberIds == null ? List.of() : List.copyOf(targetMemberIds);
  }

  /**
   * 构造不唤醒任何 Agent 的决策结果。
   *
   * @param ruleCode 命中规则编码
   * @param reason 可读理由
   * @return {@code NONE} 决策结果
   */
  public static RouteDecision none(RouteRuleCode ruleCode, String reason) {
    return new RouteDecision(RouteAction.NONE, RoutePath.NONE, ruleCode, List.of(), reason);
  }

  /**
   * 构造慢路径唤醒 Agent 的决策结果。
   *
   * @param ruleCode 命中规则编码
   * @param targets 目标 Agent 成员 ID 列表
   * @param reason 可读理由
   * @return {@code WAKE_AGENTS / SLOW} 决策结果
   */
  public static RouteDecision wakeSlow(
      RouteRuleCode ruleCode, List<String> targets, String reason) {
    return new RouteDecision(RouteAction.WAKE_AGENTS, RoutePath.SLOW, ruleCode, targets, reason);
  }
}

package com.cimi.teams.guard.domain;

import java.util.Objects;

/**
 * 防循环与并发准入纯领域判定规则（R25 / R27 / AG-044 / BG-007）。
 *
 * <p>零框架依赖，所有阈值校验与组合判定均可脱离外部存储直接单元测试。
 */
public final class GuardEvaluationRules {

  /** 防护事件查询默认条数。 */
  public static final int DEFAULT_LIMIT = 50;

  /** 防护事件查询最大条数。 */
  public static final int MAX_LIMIT = 200;

  private GuardEvaluationRules() {}

  /**
   * R27 任务暂停/取消围栏判定：当关联任务处于暂停或已取消状态且本次为链式唤醒（{@code chainDepth > 0}）时拒绝。
   *
   * @param taskPausedOrCancelled 任务（或所属根任务）是否处于暂停/已取消状态
   * @param chainDepth 当前链式唤醒深度
   * @return 防护判定结果
   */
  public static GuardCheckResult evaluateTaskFence(boolean taskPausedOrCancelled, int chainDepth) {
    validateNonNegative(chainDepth, "chainDepth");
    if (taskPausedOrCancelled && chainDepth > 0) {
      return GuardCheckResult.block(
          GuardViolationType.TASK_PAUSED_OR_CANCELLED,
          "关联任务处于暂停或已取消状态，拒绝链式唤醒（chainDepth=" + chainDepth + "）",
          null);
    }
    return GuardCheckResult.allow();
  }

  /**
   * R25 链式唤醒深度阈值判定：当 {@code chainDepth > maxChainDepth} 时拦截。
   *
   * @param chainDepth 当前链路深度
   * @param maxChainDepth 允许的最大链路深度
   * @return 防护判定结果
   */
  public static GuardCheckResult evaluateChainDepth(int chainDepth, int maxChainDepth) {
    validateNonNegative(chainDepth, "chainDepth");
    validatePositive(maxChainDepth, "maxChainDepth");
    if (chainDepth > maxChainDepth) {
      return GuardCheckResult.block(
          GuardViolationType.CHAIN_DEPTH_EXCEEDED,
          "链式唤醒深度超限：当前 " + chainDepth + "，上限 " + maxChainDepth,
          null);
    }
    return GuardCheckResult.allow();
  }

  /**
   * AG-044 成员间往返轮次阈值判定：当时间窗内往返次数超过 {@code maxPingPongTurns} 时拦截。
   *
   * @param currentPingPongTurns 当前滑动时间窗内的往返次数
   * @param maxPingPongTurns 允许的最大往返轮次
   * @return 防护判定结果
   */
  public static GuardCheckResult evaluatePingPong(long currentPingPongTurns, int maxPingPongTurns) {
    if (currentPingPongTurns < 0) {
      throw new IllegalArgumentException("currentPingPongTurns must not be negative");
    }
    validatePositive(maxPingPongTurns, "maxPingPongTurns");
    if (currentPingPongTurns > maxPingPongTurns) {
      return GuardCheckResult.block(
          GuardViolationType.PING_PONG_EXCEEDED,
          "成员间往返轮次超限：当前 " + currentPingPongTurns + "，上限 " + maxPingPongTurns,
          null);
    }
    return GuardCheckResult.allow();
  }

  /**
   * BG-007 团队并发准入判定：当在途并发 Turn 数已达到或超过团队上限时拦截。
   *
   * @param activeConcurrentTurns 当前团队活跃并发 Turn 数
   * @param maxConcurrentTurnsPerTeam 单团队最大并发 Turn 上限
   * @return 防护判定结果
   */
  public static GuardCheckResult evaluateConcurrency(
      int activeConcurrentTurns, int maxConcurrentTurnsPerTeam) {
    validateNonNegative(activeConcurrentTurns, "activeConcurrentTurns");
    validatePositive(maxConcurrentTurnsPerTeam, "maxConcurrentTurnsPerTeam");
    if (activeConcurrentTurns >= maxConcurrentTurnsPerTeam) {
      return GuardCheckResult.block(
          GuardViolationType.CONCURRENCY_LIMIT_EXCEEDED,
          "团队并发 Turn 已达上限：当前 " + activeConcurrentTurns + "，上限 " + maxConcurrentTurnsPerTeam,
          null);
    }
    return GuardCheckResult.allow();
  }

  /**
   * 生成与方向无关的成员对规范化键，使 {@code A -> B} 与 {@code B -> A} 共享同一往返计数器。
   *
   * @param memberA 成员 A ID
   * @param memberB 成员 B ID
   * @return 字典序规范化后的成员对键
   */
  public static String canonicalMemberPairKey(String memberA, String memberB) {
    Objects.requireNonNull(memberA, "memberA must not be null");
    Objects.requireNonNull(memberB, "memberB must not be null");
    return memberA.compareTo(memberB) <= 0 ? memberA + ":" + memberB : memberB + ":" + memberA;
  }

  /**
   * 规范化分页查询条数上限。
   *
   * @param limit 请求条数
   * @return 落在 {@code [1, 200]} 内的有效条数（非正数时取默认 50）
   */
  public static int clampLimit(int limit) {
    if (limit <= 0) {
      return DEFAULT_LIMIT;
    }
    return Math.min(limit, MAX_LIMIT);
  }

  private static void validateNonNegative(int value, String fieldName) {
    if (value < 0) {
      throw new IllegalArgumentException(fieldName + " must not be negative");
    }
  }

  private static void validatePositive(int value, String fieldName) {
    if (value <= 0) {
      throw new IllegalArgumentException(fieldName + " must be positive");
    }
  }
}

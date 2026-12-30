package com.cimi.teams.definition.domain;

/**
 * 防循环与频控 Guard 策略参数值对象（CD-008）。
 *
 * <p>纯 Java 不可变记录，在构造时强制校验所有参数的合法上下界，防止配置越界导致无限循环或死锁。
 *
 * @param maxChainDepth 最大链式唤醒深度（人发消息为 0，Agent 每级触发 +1）
 * @param maxPingPongTurns 时间窗内两个成员间允许的最大往返轮次
 * @param pingPongWindowSeconds 往返检测滑动时间窗（秒）
 * @param maxConcurrentTurnsPerTeam 单团队同时允许运行的 Agent Turn 并发上限
 * @param debounceWindowMs 普通聊天消息触发的防抖合并窗口（毫秒）
 */
public record GuardPolicyConfig(
    int maxChainDepth,
    int maxPingPongTurns,
    int pingPongWindowSeconds,
    int maxConcurrentTurnsPerTeam,
    long debounceWindowMs) {

  /** 最小链式唤醒深度下限。 */
  public static final int MIN_CHAIN_DEPTH = 1;

  /** 最大链式唤醒深度上限。 */
  public static final int MAX_CHAIN_DEPTH_LIMIT = 32;

  /** 最小往返轮次下限。 */
  public static final int MIN_PING_PONG_TURNS = 1;

  /** 最大往返轮次上限。 */
  public static final int MAX_PING_PONG_TURNS_LIMIT = 20;

  /** 最小往返检测时间窗（秒）。 */
  public static final int MIN_PING_PONG_WINDOW_SECONDS = 10;

  /** 最大往返检测时间窗（秒，24 小时）。 */
  public static final int MAX_PING_PONG_WINDOW_SECONDS = 86400;

  /** 单团队最小并发 Turn 下限。 */
  public static final int MIN_CONCURRENT_TURNS_PER_TEAM = 1;

  /** 单团队最大并发 Turn 上限。 */
  public static final int MAX_CONCURRENT_TURNS_PER_TEAM_LIMIT = 64;

  /** 最小防抖合并窗口（毫秒）。 */
  public static final long MIN_DEBOUNCE_WINDOW_MS = 0L;

  /** 最大防抖合并窗口（毫秒，60 秒）。 */
  public static final long MAX_DEBOUNCE_WINDOW_MS = 60000L;

  /** 一期内置默认最大链式唤醒深度。 */
  public static final int DEFAULT_MAX_CHAIN_DEPTH = 6;

  /** 一期内置默认最大往返轮次。 */
  public static final int DEFAULT_MAX_PING_PONG_TURNS = 4;

  /** 一期内置默认往返检测窗口（秒）。 */
  public static final int DEFAULT_PING_PONG_WINDOW_SECONDS = 600;

  /** 一期内置默认单团队最大并发 Turn 数。 */
  public static final int DEFAULT_MAX_CONCURRENT_TURNS_PER_TEAM = 4;

  /** 一期内置默认防抖合并窗口（毫秒）。 */
  public static final long DEFAULT_DEBOUNCE_WINDOW_MS = 2000L;

  /** 紧凑构造器：校验全部防循环与频控参数的合法区间。 */
  public GuardPolicyConfig {
    validateIntRange("maxChainDepth", maxChainDepth, MIN_CHAIN_DEPTH, MAX_CHAIN_DEPTH_LIMIT);
    validateIntRange(
        "maxPingPongTurns", maxPingPongTurns, MIN_PING_PONG_TURNS, MAX_PING_PONG_TURNS_LIMIT);
    validateIntRange(
        "pingPongWindowSeconds",
        pingPongWindowSeconds,
        MIN_PING_PONG_WINDOW_SECONDS,
        MAX_PING_PONG_WINDOW_SECONDS);
    validateIntRange(
        "maxConcurrentTurnsPerTeam",
        maxConcurrentTurnsPerTeam,
        MIN_CONCURRENT_TURNS_PER_TEAM,
        MAX_CONCURRENT_TURNS_PER_TEAM_LIMIT);
    validateLongRange(
        "debounceWindowMs", debounceWindowMs, MIN_DEBOUNCE_WINDOW_MS, MAX_DEBOUNCE_WINDOW_MS);
  }

  private static void validateIntRange(String field, int value, int min, int max) {
    if (value < min || value > max) {
      throw new IllegalArgumentException(
          field + " 必须在 [" + min + ", " + max + "] 范围内，当前值: " + value);
    }
  }

  private static void validateLongRange(String field, long value, long min, long max) {
    if (value < min || value > max) {
      throw new IllegalArgumentException(
          field + " 必须在 [" + min + ", " + max + "] 范围内，当前值: " + value);
    }
  }
}

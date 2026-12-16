package com.cimi.teams.integration.domain;

/** Pack Webhook 投递领域规则：退避、配置校验与终端判定（OP-007）。纯 Java 领域类，禁止引入框架依赖。 */
public final class PackWebhookDeliveryPolicy {

  /** 默认最大投递尝试次数。 */
  public static final int DEFAULT_MAX_ATTEMPTS = 5;

  /** 默认指数退避基数（毫秒）。 */
  public static final long DEFAULT_BACKOFF_BASE_MS = 1000L;

  /** 单次退避封顶（10 分钟）。 */
  public static final long MAX_BACKOFF_MS = 600_000L;

  /** 单次扫描最多投递的事件数。 */
  public static final int DEFAULT_BATCH_SIZE = 100;

  private PackWebhookDeliveryPolicy() {}

  /**
   * 规范化最大尝试次数，裁剪到 {@code [1, 100]}。
   *
   * @param value 原始配置值
   * @return 合法最大尝试次数
   */
  public static int normalizeMaxAttempts(Integer value) {
    if (value == null || value < 1) {
      return DEFAULT_MAX_ATTEMPTS;
    }
    return Math.min(value, 100);
  }

  /**
   * 规范化退避基数（至少 1 毫秒）。
   *
   * @param value 原始配置值
   * @return 合法退避基数
   */
  public static long normalizeBackoffBaseMs(Long value) {
    if (value == null || value < 1L) {
      return DEFAULT_BACKOFF_BASE_MS;
    }
    return value;
  }

  /**
   * 计算第 {@code attempts} 次失败后的退避延迟：{@code base * 2^(attempts-1)}，封顶 {@link #MAX_BACKOFF_MS}。
   *
   * @param attempts 已失败次数（至少 1）
   * @param baseMs 退避基数（毫秒）
   * @return 下次重试延迟（毫秒）
   */
  public static long nextRetryDelayMs(int attempts, long baseMs) {
    long exponent = Math.min(Math.max(attempts, 1) - 1, 20);
    long delay = Math.min(baseMs, MAX_BACKOFF_MS) << exponent;
    return Math.min(delay, MAX_BACKOFF_MS);
  }
}

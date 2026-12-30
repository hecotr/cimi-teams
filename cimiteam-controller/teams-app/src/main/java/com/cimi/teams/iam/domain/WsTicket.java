package com.cimi.teams.iam.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * WebSocket 一次性连接票据值对象（ACC-008）。
 *
 * <p>默认有效期 30 秒，仅允许在有效期内消费一次；重复消费或过期消费均抛出 {@link TeamsErrorCode#WS_4011}。
 */
public final class WsTicket {

  /** 默认有效期（秒），对齐 {@code phase1-api.md §2}。 */
  public static final long DEFAULT_TTL_SECONDS = 30L;

  /** 默认有效期时长。 */
  public static final Duration DEFAULT_TTL = Duration.ofSeconds(DEFAULT_TTL_SECONDS);

  private final String ticket;
  private final String userId;
  private final Instant issuedAt;
  private final Instant expiresAt;
  private final boolean consumed;

  private WsTicket(
      String ticket, String userId, Instant issuedAt, Instant expiresAt, boolean consumed) {
    this.ticket = requireNonBlank(ticket, "WS 票据不能为空");
    this.userId = requireNonBlank(userId, "用户 ID 不能为空");
    this.issuedAt = Objects.requireNonNull(issuedAt, "issuedAt must not be null");
    this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt must not be null");
    this.consumed = consumed;
  }

  /**
   * 按默认 30 秒 TTL 签发一次性 WebSocket 票据。
   *
   * @param ticket 随机票据令牌
   * @param userId 归属用户 ID
   * @param now 签发时间
   * @return 新的 {@link WsTicket} 实例
   */
  public static WsTicket issue(String ticket, String userId, Instant now) {
    return issue(ticket, userId, now, DEFAULT_TTL);
  }

  /**
   * 按指定 TTL 签发一次性 WebSocket 票据。
   *
   * @param ticket 随机票据令牌
   * @param userId 归属用户 ID
   * @param now 签发时间
   * @param ttl 有效期，必须大于 0
   * @return 新的 {@link WsTicket} 实例
   */
  public static WsTicket issue(String ticket, String userId, Instant now, Duration ttl) {
    Objects.requireNonNull(now, "now must not be null");
    if (ttl == null || ttl.isZero() || ttl.isNegative()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "WS 票据有效期必须大于 0");
    }
    return new WsTicket(ticket, userId, now, now.plus(ttl), false);
  }

  /**
   * 判断票据在指定时间点是否已过期。
   *
   * @param now 当前时间
   * @return {@code true} 表示已过期
   */
  public boolean isExpired(Instant now) {
    Objects.requireNonNull(now, "now must not be null");
    return !now.isBefore(expiresAt);
  }

  /**
   * 计算票据在指定时间点的剩余有效秒数（最小为 0）。
   *
   * @param now 当前时间
   * @return 剩余有效秒数
   */
  public long remainingTtlSeconds(Instant now) {
    Objects.requireNonNull(now, "now must not be null");
    if (isExpired(now)) {
      return 0L;
    }
    return Duration.between(now, expiresAt).getSeconds();
  }

  /**
   * 消费当前票据并返回已消费状态的新值对象。
   *
   * @param now 消费时间
   * @return 已标记为消费的 {@link WsTicket}
   * @throws BizException 若票据已消费或已过期，抛出 {@link TeamsErrorCode#WS_4011}
   */
  public WsTicket consume(Instant now) {
    if (consumed) {
      throw new BizException(TeamsErrorCode.WS_4011, "WebSocket 票据已使用");
    }
    if (isExpired(now)) {
      throw new BizException(TeamsErrorCode.WS_4011, "WebSocket 票据已过期");
    }
    return new WsTicket(ticket, userId, issuedAt, expiresAt, true);
  }

  public String getTicket() {
    return ticket;
  }

  public String getUserId() {
    return userId;
  }

  public Instant getIssuedAt() {
    return issuedAt;
  }

  public Instant getExpiresAt() {
    return expiresAt;
  }

  public boolean isConsumed() {
    return consumed;
  }

  private static String requireNonBlank(String value, String message) {
    if (value == null || value.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, message);
    }
    return value.trim();
  }
}

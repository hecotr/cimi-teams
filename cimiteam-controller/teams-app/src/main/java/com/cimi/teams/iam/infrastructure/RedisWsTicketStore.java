package com.cimi.teams.iam.infrastructure;

import com.cimi.teams.iam.domain.WsTicket;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 基于 Redis {@link StringRedisTemplate} 的 WebSocket 一次性票据存储实现。
 *
 * <p>利用 Redis {@code GETDEL}（{@code opsForValue().getAndDelete}）单命令实现并发安全的原子一次性消费，避免竞态重放。
 */
@Component
public class RedisWsTicketStore implements WsTicketStore {

  /** Redis 键前缀。 */
  public static final String KEY_PREFIX = "teams:iam:ws-ticket:";

  private final StringRedisTemplate redisTemplate;

  /**
   * 构造基于 Redis 的票据存储。
   *
   * @param redisTemplate Spring Redis 字符串模板
   */
  public RedisWsTicketStore(StringRedisTemplate redisTemplate) {
    this.redisTemplate = Objects.requireNonNull(redisTemplate, "redisTemplate must not be null");
  }

  @Override
  public void save(WsTicket ticket, Duration ttl) {
    Objects.requireNonNull(ticket, "ticket must not be null");
    Objects.requireNonNull(ttl, "ttl must not be null");
    redisTemplate.opsForValue().set(buildKey(ticket.getTicket()), ticket.getUserId(), ttl);
  }

  @Override
  public Optional<String> consumeAtomically(String ticket) {
    if (ticket == null || ticket.isBlank()) {
      return Optional.empty();
    }
    String userId = redisTemplate.opsForValue().getAndDelete(buildKey(ticket.trim()));
    if (userId == null || userId.isBlank()) {
      return Optional.empty();
    }
    return Optional.of(userId);
  }

  private static String buildKey(String ticket) {
    return KEY_PREFIX + ticket;
  }
}

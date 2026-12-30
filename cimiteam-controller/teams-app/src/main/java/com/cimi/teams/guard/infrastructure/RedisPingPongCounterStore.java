package com.cimi.teams.guard.infrastructure;

import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Duration;
import java.util.Objects;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 基于 Redis ZSET 滑动时间窗的成员往返计数器实现（AG-044）。
 *
 * <p>键格式：{@code gd:pingpong:{teamSessionId}:{memberPairKey}}，以毫秒时间戳作为 score，每次写入前裁剪窗口外历史记录并刷新键过期时间。
 */
@Component
public class RedisPingPongCounterStore implements PingPongCounterStore {

  /** Redis 滑动时间窗键前缀。 */
  public static final String KEY_PREFIX = "gd:pingpong:";

  private static final long MILLIS_PER_SECOND = 1000L;

  private final StringRedisTemplate redisTemplate;

  /**
   * 构造基于 Redis 的滑动时间窗计数器。
   *
   * @param redisTemplate Redis 字符串模板
   */
  public RedisPingPongCounterStore(StringRedisTemplate redisTemplate) {
    this.redisTemplate = Objects.requireNonNull(redisTemplate, "redisTemplate must not be null");
  }

  @Override
  public long incrementAndGet(String teamSessionId, String memberPairKey, int windowSeconds) {
    String key = buildKey(teamSessionId, memberPairKey);
    long nowMillis = System.currentTimeMillis();
    long windowStartMillis = nowMillis - (long) windowSeconds * MILLIS_PER_SECOND;
    String uniqueMember = nowMillis + ":" + IdGenerator.nextId();

    redisTemplate.opsForZSet().removeRangeByScore(key, 0D, (double) windowStartMillis);
    redisTemplate.opsForZSet().add(key, uniqueMember, (double) nowMillis);
    redisTemplate.expire(key, Duration.ofSeconds(Math.max(1L, (long) windowSeconds)));
    Long count = redisTemplate.opsForZSet().zCard(key);
    return count == null ? 1L : count;
  }

  @Override
  public long getCount(String teamSessionId, String memberPairKey, int windowSeconds) {
    String key = buildKey(teamSessionId, memberPairKey);
    long nowMillis = System.currentTimeMillis();
    long windowStartMillis = nowMillis - (long) windowSeconds * MILLIS_PER_SECOND;

    redisTemplate.opsForZSet().removeRangeByScore(key, 0D, (double) windowStartMillis);
    Long count = redisTemplate.opsForZSet().zCard(key);
    return count == null ? 0L : count;
  }

  /**
   * 构造 Redis 计数键名。
   *
   * @param teamSessionId 协作会话 ID
   * @param memberPairKey 成员对键
   * @return Redis 键名
   */
  public static String buildKey(String teamSessionId, String memberPairKey) {
    return KEY_PREFIX + teamSessionId + ":" + memberPairKey;
  }
}

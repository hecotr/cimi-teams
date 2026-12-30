package com.cimi.teams.guard.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;

/** {@link RedisPingPongCounterStore} 滑动时间窗计数单元测试。 */
class RedisPingPongCounterStoreTest {

  @Test
  @SuppressWarnings("unchecked")
  void incrementAndGetPrunesWindowAddsMemberAndRefreshesTtl() {
    StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
    ZSetOperations<String, String> zSetOps = mock(ZSetOperations.class);
    when(redisTemplate.opsForZSet()).thenReturn(zSetOps);

    String expectedKey = RedisPingPongCounterStore.buildKey("sess-1", "a:b");
    when(zSetOps.zCard(expectedKey)).thenReturn(3L);

    RedisPingPongCounterStore store = new RedisPingPongCounterStore(redisTemplate);
    long count = store.incrementAndGet("sess-1", "a:b", 600);

    assertThat(count).isEqualTo(3L);
    verify(zSetOps).removeRangeByScore(eq(expectedKey), eq(0D), anyDouble());
    verify(zSetOps).add(eq(expectedKey), any(), anyDouble());
    verify(redisTemplate).expire(expectedKey, Duration.ofSeconds(600));
  }
}

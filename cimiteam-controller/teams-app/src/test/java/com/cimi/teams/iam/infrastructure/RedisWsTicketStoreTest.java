package com.cimi.teams.iam.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.cimi.teams.iam.domain.WsTicket;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/** {@link RedisWsTicketStore} 单元测试。 */
class RedisWsTicketStoreTest {

  private StringRedisTemplate redisTemplate;
  private ValueOperations<String, String> valueOperations;
  private RedisWsTicketStore store;

  @BeforeEach
  @SuppressWarnings("unchecked")
  void setUp() {
    redisTemplate = mock(StringRedisTemplate.class);
    valueOperations = mock(ValueOperations.class);
    when(redisTemplate.opsForValue()).thenReturn(valueOperations);
    store = new RedisWsTicketStore(redisTemplate);
  }

  @Test
  void saveShouldWriteKeyWithPrefixAndTtl() {
    Instant now = Instant.parse("2027-01-10T08:00:00Z");
    WsTicket ticket = WsTicket.issue("tk-123", "user-1", now);

    store.save(ticket, WsTicket.DEFAULT_TTL);

    verify(valueOperations)
        .set(RedisWsTicketStore.KEY_PREFIX + "tk-123", "user-1", Duration.ofSeconds(30));
  }

  @Test
  void consumeAtomicallyShouldUseGetAndDelete() {
    when(valueOperations.getAndDelete(RedisWsTicketStore.KEY_PREFIX + "tk-123"))
        .thenReturn("user-1")
        .thenReturn(null);

    assertThat(store.consumeAtomically("tk-123")).contains("user-1");
    assertThat(store.consumeAtomically("tk-123")).isEmpty();
  }

  @Test
  void consumeAtomicallyShouldReturnEmptyForBlankTicket() {
    assertThat(store.consumeAtomically("   ")).isEmpty();
    assertThat(store.consumeAtomically(null)).isEmpty();
    verifyNoInteractions(valueOperations);
  }
}

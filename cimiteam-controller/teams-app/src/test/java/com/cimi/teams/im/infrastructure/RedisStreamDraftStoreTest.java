package com.cimi.teams.im.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cimi.teams.im.api.StreamSnapshotDto;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import tools.jackson.databind.json.JsonMapper;

/** {@link RedisStreamDraftStore} Redis 键规范与递增计数器（R5）单元测试。 */
class RedisStreamDraftStoreTest {

  private StringRedisTemplate redisTemplate;
  private ValueOperations<String, String> valueOps;
  private SetOperations<String, String> setOps;
  private RedisStreamDraftStore store;

  @SuppressWarnings("unchecked")
  @BeforeEach
  void setUp() {
    redisTemplate = mock(StringRedisTemplate.class);
    valueOps = mock(ValueOperations.class);
    setOps = mock(SetOperations.class);
    when(redisTemplate.opsForValue()).thenReturn(valueOps);
    when(redisTemplate.opsForSet()).thenReturn(setOps);
    store = new RedisStreamDraftStore(redisTemplate, JsonMapper.builder().build());
  }

  @Test
  void startDraftAndAppendDeltaUseCanonicalActDraftSeqKeyR5() {
    StreamSnapshotDto started = store.startDraft("c1", "d-100", "act-1", "m-agent", null, 1);
    assertThat(started.active()).isTrue();
    assertThat(started.draftId()).isEqualTo("d-100");
    verify(valueOps).set(eq("act:draft:d-100:seq"), eq("0"), any(Duration.class));
    verify(setOps).add("act:conv:c1:drafts", "d-100");

    when(valueOps.increment("act:draft:d-100:seq")).thenReturn(1L);
    long deltaSeq = store.appendDelta("d-100", "chunk1");
    assertThat(deltaSeq).isEqualTo(1L);
  }
}

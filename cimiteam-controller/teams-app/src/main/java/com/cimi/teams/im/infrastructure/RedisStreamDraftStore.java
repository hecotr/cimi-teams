package com.cimi.teams.im.infrastructure;

import com.cimi.teams.im.api.ActiveDraftDto;
import com.cimi.teams.im.api.StreamSnapshotDto;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * 基于 Redis {@link StringRedisTemplate} 的流式草稿状态存储实现（R5 / R6）。
 *
 * <p>严格使用 {@code act:draft:{draftId}:seq} 作为每个草稿内的原子递增计数器。
 */
@Component
public class RedisStreamDraftStore implements StreamDraftStore {

  /** 增量序号 Redis 键前缀：{@code act:draft:{draftId}:seq}（R5）。 */
  public static final String DRAFT_KEY_PREFIX = "act:draft:";

  /** 增量序号 Redis 键后缀。 */
  public static final String SEQ_KEY_SUFFIX = ":seq";

  /** 草稿快照 Redis 键后缀。 */
  public static final String SNAPSHOT_KEY_SUFFIX = ":snapshot";

  /** Activation 到草稿 ID 映射键前缀。 */
  public static final String ACTIVATION_DRAFT_KEY_PREFIX = "act:activation:";

  /** 会话活跃草稿集合键前缀。 */
  public static final String CONV_ACTIVE_DRAFTS_KEY_PREFIX = "act:conv:";

  /** 草稿快照在 Redis 中的默认保留时长。 */
  private static final Duration DRAFT_TTL = Duration.ofHours(2);

  private final StringRedisTemplate redisTemplate;
  private final ObjectMapper objectMapper;

  /**
   * Spring 自动装配构造器。
   *
   * @param redisTemplate Redis 字符串模板
   * @param objectMapperProvider 可选 Jackson 3 ObjectMapper
   */
  @Autowired
  public RedisStreamDraftStore(
      StringRedisTemplate redisTemplate, ObjectProvider<ObjectMapper> objectMapperProvider) {
    this(redisTemplate, objectMapperProvider.getIfAvailable(() -> JsonMapper.builder().build()));
  }

  /**
   * 单元测试友好构造器。
   *
   * @param redisTemplate Redis 字符串模板
   * @param objectMapper Jackson 3 ObjectMapper
   */
  public RedisStreamDraftStore(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
    this.redisTemplate = Objects.requireNonNull(redisTemplate, "redisTemplate must not be null");
    this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
  }

  @Override
  public StreamSnapshotDto startDraft(
      String conversationId,
      String draftId,
      String activationId,
      String senderMemberId,
      String replyToMessageId,
      int attempt) {
    StreamSnapshotDto snapshot =
        new StreamSnapshotDto(
            draftId,
            activationId,
            conversationId,
            senderMemberId,
            replyToMessageId,
            Math.max(1, attempt),
            0L,
            "",
            List.of(),
            List.of(),
            true,
            Instant.now());
    saveSnapshot(snapshot);
    redisTemplate.opsForValue().set(seqKey(draftId), "0", DRAFT_TTL);
    if (activationId != null && !activationId.isBlank()) {
      redisTemplate.opsForValue().set(activationKey(activationId), draftId, DRAFT_TTL);
    }
    redisTemplate.opsForSet().add(convActiveDraftsKey(conversationId), draftId);
    redisTemplate.expire(convActiveDraftsKey(conversationId), DRAFT_TTL);
    return snapshot;
  }

  @Override
  public long appendDelta(String draftId, String deltaText) {
    Long nextSeq = redisTemplate.opsForValue().increment(seqKey(draftId));
    long deltaSeq = nextSeq == null ? 1L : nextSeq;
    redisTemplate.expire(seqKey(draftId), DRAFT_TTL);
    findByDraftId(draftId)
        .ifPresent(
            current -> {
              String updatedText =
                  (current.accumulatedText() == null ? "" : current.accumulatedText())
                      + (deltaText == null ? "" : deltaText);
              StreamSnapshotDto updated =
                  new StreamSnapshotDto(
                      current.draftId(),
                      current.activationId(),
                      current.conversationId(),
                      current.senderMemberId(),
                      current.replyToMessageId(),
                      current.attempt(),
                      deltaSeq,
                      updatedText,
                      current.tools(),
                      current.planEntries(),
                      current.active(),
                      Instant.now());
              saveSnapshot(updated);
            });
    return deltaSeq;
  }

  @Override
  public void recordToolProgress(String draftId, Map<String, Object> toolCall) {
    if (toolCall == null) {
      return;
    }
    findByDraftId(draftId)
        .ifPresent(
            current -> {
              List<Map<String, Object>> tools = new ArrayList<>(current.tools());
              Object incomingId = toolCall.get("toolCallId");
              boolean replaced = false;
              if (incomingId != null) {
                for (int i = 0; i < tools.size(); i++) {
                  if (incomingId.equals(tools.get(i).get("toolCallId"))) {
                    tools.set(i, new LinkedHashMap<>(toolCall));
                    replaced = true;
                    break;
                  }
                }
              }
              if (!replaced) {
                tools.add(new LinkedHashMap<>(toolCall));
              }
              StreamSnapshotDto updated =
                  new StreamSnapshotDto(
                      current.draftId(),
                      current.activationId(),
                      current.conversationId(),
                      current.senderMemberId(),
                      current.replyToMessageId(),
                      current.attempt(),
                      current.lastDeltaSeq(),
                      current.accumulatedText(),
                      List.copyOf(tools),
                      current.planEntries(),
                      current.active(),
                      Instant.now());
              saveSnapshot(updated);
            });
  }

  @Override
  public void updatePlan(String draftId, List<Map<String, Object>> planEntries) {
    findByDraftId(draftId)
        .ifPresent(
            current -> {
              List<Map<String, Object>> copy =
                  planEntries == null ? List.of() : List.copyOf(planEntries);
              StreamSnapshotDto updated =
                  new StreamSnapshotDto(
                      current.draftId(),
                      current.activationId(),
                      current.conversationId(),
                      current.senderMemberId(),
                      current.replyToMessageId(),
                      current.attempt(),
                      current.lastDeltaSeq(),
                      current.accumulatedText(),
                      current.tools(),
                      copy,
                      current.active(),
                      Instant.now());
              saveSnapshot(updated);
            });
  }

  @Override
  public Optional<StreamSnapshotDto> finishDraft(String conversationId, String draftId) {
    if (conversationId != null && !conversationId.isBlank()) {
      redisTemplate.opsForSet().remove(convActiveDraftsKey(conversationId), draftId);
    }
    Optional<StreamSnapshotDto> existing = findByDraftId(draftId);
    if (existing.isEmpty()) {
      return Optional.empty();
    }
    StreamSnapshotDto current = existing.get();
    StreamSnapshotDto finished =
        new StreamSnapshotDto(
            current.draftId(),
            current.activationId(),
            current.conversationId(),
            current.senderMemberId(),
            current.replyToMessageId(),
            current.attempt(),
            current.lastDeltaSeq(),
            current.accumulatedText(),
            current.tools(),
            current.planEntries(),
            false,
            Instant.now());
    saveSnapshot(finished);
    return Optional.of(finished);
  }

  @Override
  public Optional<StreamSnapshotDto> findByDraftId(String draftId) {
    if (draftId == null || draftId.isBlank()) {
      return Optional.empty();
    }
    String raw = redisTemplate.opsForValue().get(snapshotKey(draftId));
    if (raw == null || raw.isBlank()) {
      return Optional.empty();
    }
    try {
      return Optional.of(objectMapper.readValue(raw, StreamSnapshotDto.class));
    } catch (Exception e) {
      throw new IllegalStateException("Failed to deserialize stream snapshot for " + draftId, e);
    }
  }

  @Override
  public Optional<StreamSnapshotDto> findByActivationId(String activationId) {
    if (activationId == null || activationId.isBlank()) {
      return Optional.empty();
    }
    String draftId = redisTemplate.opsForValue().get(activationKey(activationId));
    if (draftId == null || draftId.isBlank()) {
      return Optional.empty();
    }
    return findByDraftId(draftId);
  }

  @Override
  public List<ActiveDraftDto> listActiveDrafts(String conversationId) {
    if (conversationId == null || conversationId.isBlank()) {
      return List.of();
    }
    Set<String> draftIds = redisTemplate.opsForSet().members(convActiveDraftsKey(conversationId));
    if (draftIds == null || draftIds.isEmpty()) {
      return List.of();
    }
    List<ActiveDraftDto> result = new ArrayList<>();
    for (String draftId : draftIds) {
      findByDraftId(draftId)
          .filter(StreamSnapshotDto::active)
          .map(
              s ->
                  new ActiveDraftDto(
                      s.draftId(),
                      s.activationId(),
                      s.senderMemberId(),
                      s.attempt(),
                      s.lastDeltaSeq()))
          .ifPresent(result::add);
    }
    return List.copyOf(result);
  }

  private void saveSnapshot(StreamSnapshotDto snapshot) {
    try {
      String json = objectMapper.writeValueAsString(snapshot);
      redisTemplate.opsForValue().set(snapshotKey(snapshot.draftId()), json, DRAFT_TTL);
    } catch (Exception e) {
      throw new IllegalStateException(
          "Failed to serialize stream snapshot for " + snapshot.draftId(), e);
    }
  }

  /**
   * 构建草稿增量序号 Redis 键：{@code act:draft:{draftId}:seq}。
   *
   * @param draftId 草稿 ID
   * @return Redis 键名
   */
  public static String seqKey(String draftId) {
    return DRAFT_KEY_PREFIX + draftId + SEQ_KEY_SUFFIX;
  }

  private static String snapshotKey(String draftId) {
    return DRAFT_KEY_PREFIX + draftId + SNAPSHOT_KEY_SUFFIX;
  }

  private static String activationKey(String activationId) {
    return ACTIVATION_DRAFT_KEY_PREFIX + activationId + ":draft";
  }

  private static String convActiveDraftsKey(String conversationId) {
    return CONV_ACTIVE_DRAFTS_KEY_PREFIX + conversationId + ":drafts";
  }
}

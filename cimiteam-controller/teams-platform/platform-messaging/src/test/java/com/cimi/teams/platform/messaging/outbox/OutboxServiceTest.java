package com.cimi.teams.platform.messaging.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.platform.data.entity.BaseEntity;
import com.cimi.teams.platform.messaging.envelope.EventEnvelope;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class OutboxServiceTest {

  private static final ZoneId BEIJING_ZONE = ZoneId.of("Asia/Shanghai");
  private static final Instant FIXED_INSTANT = Instant.parse("2026-12-12T06:00:00Z");

  @Mock private OutboxEventMapper mapper;

  private ObjectMapper objectMapper;
  private Clock fixedClock;
  private OutboxService outboxService;

  @BeforeEach
  void setUp() {
    objectMapper = JsonMapper.builder().build();
    fixedClock = Clock.fixed(FIXED_INSTANT, BEIJING_ZONE);
    outboxService = new OutboxService(mapper, objectMapper, fixedClock);
  }

  @Test
  void shouldSerializeEnvelopeAndInsertPendingOutboxEvent() {
    String aggregateId = IdGenerator.nextId();
    String causationId = IdGenerator.nextId();
    String correlationId = IdGenerator.nextId();
    EventEnvelope<Map<String, Object>> envelope =
        EventEnvelope.of(
            "mailbox.ready",
            "MEMBER_SESSION",
            aggregateId,
            causationId,
            correlationId,
            Map.of("readyCount", 3));

    OutboxEventEntity saved = outboxService.append("teams.mailbox", aggregateId, envelope);

    ArgumentCaptor<OutboxEventEntity> captor = ArgumentCaptor.forClass(OutboxEventEntity.class);
    verify(mapper).insert(captor.capture());
    OutboxEventEntity inserted = captor.getValue();

    assertThat(saved).isSameAs(inserted);
    assertThat(inserted.getTopic()).isEqualTo("teams.mailbox");
    assertThat(inserted.getPartitionKey()).isEqualTo(aggregateId);
    assertThat(inserted.getEventType()).isEqualTo("mailbox.ready");
    assertThat(inserted.getStatus()).isEqualTo(OutboxStatus.PENDING.name());
    assertThat(inserted.getAttempts()).isZero();
    assertThat(inserted.getNextRetryAt()).isNull();
    assertThat(inserted.getPublishedAt()).isNull();

    JsonNode payloadNode = objectMapper.readTree(inserted.getPayload());
    assertThat(payloadNode.get("eventId").asString()).isEqualTo(envelope.eventId());
    assertThat(payloadNode.get("data").get("readyCount").asInt()).isEqualTo(3);

    JsonNode headersNode = objectMapper.readTree(inserted.getHeaders());
    assertThat(headersNode.get("eventId").asString()).isEqualTo(envelope.eventId());
    assertThat(headersNode.get("causationId").asString()).isEqualTo(causationId);
    assertThat(headersNode.get("correlationId").asString()).isEqualTo(correlationId);
  }

  @Test
  void shouldRejectInvalidAppendArguments() {
    EventEnvelope<String> envelope =
        EventEnvelope.of("mailbox.ready", "MEMBER_SESSION", IdGenerator.nextId(), "payload");

    assertThatThrownBy(() -> outboxService.append(" ", "key-1", envelope))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);

    assertThatThrownBy(() -> outboxService.append("teams.mailbox", "", envelope))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);

    assertThatThrownBy(() -> outboxService.append("teams.mailbox", "key-1", null))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }

  @Test
  void shouldWrapSerializationFailureAsCommon5000() {
    ObjectMapper brokenMapper = mock(ObjectMapper.class);
    when(brokenMapper.writeValueAsString(any())).thenThrow(mock(JacksonException.class));
    OutboxService serviceWithBrokenMapper = new OutboxService(mapper, brokenMapper, fixedClock);
    EventEnvelope<String> envelope =
        EventEnvelope.of("mailbox.ready", "MEMBER_SESSION", IdGenerator.nextId(), "payload");

    assertThatThrownBy(() -> serviceWithBrokenMapper.append("teams.mailbox", "key-1", envelope))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_5000);
  }

  @Test
  @SuppressWarnings("unchecked")
  void shouldFetchPendingBatchWithLimitValidation() {
    OutboxEventEntity entity = new OutboxEventEntity();
    entity.setId(IdGenerator.nextId());
    entity.setStatus(OutboxStatus.PENDING.name());
    when(mapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(entity));

    List<OutboxEventEntity> batch = outboxService.fetchPendingBatch(50);

    assertThat(batch).containsExactly(entity);
    verify(mapper).selectList(any(QueryWrapper.class));

    assertThatThrownBy(() -> outboxService.fetchPendingBatch(0))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }

  @Test
  @SuppressWarnings("unchecked")
  void shouldMarkSentWithPublishedTimestamp() {
    String id = IdGenerator.nextId();

    outboxService.markSent(id);

    ArgumentCaptor<UpdateWrapper<OutboxEventEntity>> captor =
        ArgumentCaptor.forClass(UpdateWrapper.class);
    verify(mapper).update(isNull(), captor.capture());
    String sqlSet = captor.getValue().getSqlSet();
    assertThat(sqlSet).contains("status").contains("published_at").contains("next_retry_at");
  }

  @Test
  @SuppressWarnings("unchecked")
  void shouldScheduleExponentialBackoffWhenBelowMaxRetries() {
    String id = IdGenerator.nextId();
    LocalDateTime expectedNow = LocalDateTime.now(fixedClock);

    OutboxStatus status = outboxService.markRetryOrDead(id, 1, 5, "broker timeout");

    assertThat(status).isEqualTo(OutboxStatus.PENDING);
    assertThat(outboxService.calculateBackoffDelay(1)).isEqualTo(Duration.ofSeconds(5));
    assertThat(outboxService.calculateBackoffDelay(2)).isEqualTo(Duration.ofSeconds(10));
    assertThat(outboxService.calculateBackoffDelay(3)).isEqualTo(Duration.ofSeconds(20));
    assertThat(outboxService.calculateBackoffDelay(10)).isEqualTo(OutboxService.MAX_BACKOFF_DELAY);

    ArgumentCaptor<UpdateWrapper<OutboxEventEntity>> captor =
        ArgumentCaptor.forClass(UpdateWrapper.class);
    verify(mapper).update(isNull(), captor.capture());
    UpdateWrapper<OutboxEventEntity> wrapper = captor.getValue();
    assertThat(wrapper.getSqlSet())
        .contains("status")
        .contains("attempts")
        .contains("next_retry_at");
    assertThat(wrapper.getParamNameValuePairs().values())
        .contains(OutboxStatus.PENDING.name(), 2, expectedNow.plusSeconds(10));
  }

  @Test
  @SuppressWarnings("unchecked")
  void shouldMarkDeadWhenAttemptsReachMaxRetries() {
    String id = IdGenerator.nextId();

    OutboxStatus status = outboxService.markRetryOrDead(id, 4, 5, "fatal broker error");

    assertThat(status).isEqualTo(OutboxStatus.DEAD);
    ArgumentCaptor<UpdateWrapper<OutboxEventEntity>> captor =
        ArgumentCaptor.forClass(UpdateWrapper.class);
    verify(mapper).update(isNull(), captor.capture());
    UpdateWrapper<OutboxEventEntity> wrapper = captor.getValue();
    assertThat(wrapper.getParamNameValuePairs().values()).contains(OutboxStatus.DEAD.name(), 5);
  }

  @Test
  void shouldMapOutboxEventEntityToV2TableAndExtendBaseEntity() {
    assertThat(BaseEntity.class).isAssignableFrom(OutboxEventEntity.class);
    TableName tableName = OutboxEventEntity.class.getAnnotation(TableName.class);
    assertThat(tableName).isNotNull();
    assertThat(tableName.value()).isEqualTo("outbox_event");
  }
}

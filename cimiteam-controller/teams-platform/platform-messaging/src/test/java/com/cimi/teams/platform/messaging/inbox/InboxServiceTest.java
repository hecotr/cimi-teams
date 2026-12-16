package com.cimi.teams.platform.messaging.inbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.platform.data.entity.BaseEntity;
import com.cimi.teams.platform.messaging.envelope.EventEnvelope;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;

@ExtendWith(MockitoExtension.class)
class InboxServiceTest {

  private static final ZoneId BEIJING_ZONE = ZoneId.of("Asia/Shanghai");
  private static final Instant FIXED_INSTANT = Instant.parse("2026-12-12T06:00:00Z");

  @Mock private InboxRecordMapper mapper;

  private Clock fixedClock;
  private InboxService inboxService;

  @BeforeEach
  void setUp() {
    fixedClock = Clock.fixed(FIXED_INSTANT, BEIJING_ZONE);
    inboxService = new InboxService(mapper, fixedClock);
  }

  @Test
  @SuppressWarnings("unchecked")
  void shouldInsertRecordAndExecuteHandlerOnFirstConsumption() {
    String eventId = IdGenerator.nextId();
    when(mapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);
    AtomicInteger executions = new AtomicInteger();

    boolean consumed =
        inboxService.tryConsume(
            "router-consumer", eventId, "message.created", executions::incrementAndGet);

    assertThat(consumed).isTrue();
    assertThat(executions.get()).isEqualTo(1);

    ArgumentCaptor<InboxRecordEntity> captor = ArgumentCaptor.forClass(InboxRecordEntity.class);
    verify(mapper).insert(captor.capture());
    InboxRecordEntity record = captor.getValue();
    assertThat(record.getConsumer()).isEqualTo("router-consumer");
    assertThat(record.getEventId()).isEqualTo(eventId);
    assertThat(record.getProcessedAt()).isEqualTo(LocalDateTime.now(fixedClock));
  }

  @Test
  @SuppressWarnings("unchecked")
  void shouldSkipHandlerWhenAlreadyConsumed() {
    String eventId = IdGenerator.nextId();
    when(mapper.selectCount(any(QueryWrapper.class))).thenReturn(1L);
    AtomicInteger executions = new AtomicInteger();

    boolean consumed =
        inboxService.tryConsume(
            "router-consumer", eventId, "message.created", executions::incrementAndGet);

    assertThat(consumed).isFalse();
    assertThat(executions.get()).isZero();
    verify(mapper, never()).insert(any(InboxRecordEntity.class));
  }

  @Test
  @SuppressWarnings("unchecked")
  void shouldTreatDuplicateKeyExceptionAsDuplicateConsumption() {
    String eventId = IdGenerator.nextId();
    when(mapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);
    when(mapper.insert(any(InboxRecordEntity.class)))
        .thenThrow(new DuplicateKeyException("uk_inbox_consumer_event violation"));
    AtomicInteger executions = new AtomicInteger();

    boolean consumed =
        inboxService.tryConsume(
            "router-consumer", eventId, "message.created", executions::incrementAndGet);

    assertThat(consumed).isFalse();
    assertThat(executions.get()).isZero();
  }

  @Test
  @SuppressWarnings("unchecked")
  void shouldSupportEnvelopeOverload() {
    EventEnvelope<String> envelope =
        EventEnvelope.of("mailbox.ready", "MEMBER_SESSION", IdGenerator.nextId(), "data");
    when(mapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);
    AtomicInteger executions = new AtomicInteger();

    boolean consumed =
        inboxService.tryConsume("mailbox-consumer", envelope, executions::incrementAndGet);

    assertThat(consumed).isTrue();
    assertThat(executions.get()).isEqualTo(1);
  }

  @Test
  void shouldRejectInvalidArguments() {
    String eventId = IdGenerator.nextId();

    assertThatThrownBy(() -> inboxService.tryConsume(" ", eventId, "evt", () -> {}))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);

    assertThatThrownBy(() -> inboxService.tryConsume("consumer", "", "evt", () -> {}))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);

    assertThatThrownBy(() -> inboxService.tryConsume("consumer", eventId, " ", () -> {}))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);

    assertThatThrownBy(() -> inboxService.tryConsume("consumer", eventId, "evt", null))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }

  @Test
  void shouldMapInboxRecordEntityToV2TableAndExtendBaseEntity() {
    assertThat(BaseEntity.class).isAssignableFrom(InboxRecordEntity.class);
    TableName tableName = InboxRecordEntity.class.getAnnotation(TableName.class);
    assertThat(tableName).isNotNull();
    assertThat(tableName.value()).isEqualTo("inbox_record");
  }
}

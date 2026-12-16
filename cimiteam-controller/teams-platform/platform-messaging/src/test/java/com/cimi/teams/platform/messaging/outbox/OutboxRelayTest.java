package com.cimi.teams.platform.messaging.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.cimi.teams.platform.core.id.IdGenerator;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.scheduling.annotation.Scheduled;

@ExtendWith(MockitoExtension.class)
class OutboxRelayTest {

  @Mock private OutboxService outboxService;
  @Mock private KafkaTemplate<String, String> kafkaTemplate;

  private OutboxRelay outboxRelay;

  @BeforeEach
  void setUp() {
    outboxRelay = new OutboxRelay(outboxService, kafkaTemplate, 50, 3, Duration.ofSeconds(5));
  }

  @Test
  void shouldReturnEmptyResultWhenNoPendingEvents() {
    when(outboxService.fetchPendingBatch(50)).thenReturn(List.of());

    OutboxRelay.RelayResult result = outboxRelay.relayBatch();

    assertThat(result).isEqualTo(OutboxRelay.RelayResult.empty());
    verifyNoInteractions(kafkaTemplate);
  }

  @Test
  @SuppressWarnings("unchecked")
  void shouldMarkSentWhenKafkaSendSucceeds() {
    OutboxEventEntity event = buildEvent(IdGenerator.nextId(), "teams.mailbox", "key-1", "{}", 0);
    when(outboxService.fetchPendingBatch(50)).thenReturn(List.of(event));
    SendResult<String, String> sendResult = mock(SendResult.class);
    when(kafkaTemplate.send("teams.mailbox", "key-1", "{}"))
        .thenReturn(CompletableFuture.completedFuture(sendResult));

    OutboxRelay.RelayResult result = outboxRelay.relayBatch();

    assertThat(result).isEqualTo(new OutboxRelay.RelayResult(1, 1, 0, 0));
    verify(kafkaTemplate).send("teams.mailbox", "key-1", "{}");
    verify(outboxService).markSent(event.getId());
    verify(outboxService, never()).markRetryOrDead(anyString(), anyInt(), anyInt(), anyString());
  }

  @Test
  void shouldMarkRetryWhenKafkaSendFailsBelowMaxRetries() {
    OutboxEventEntity event = buildEvent(IdGenerator.nextId(), "teams.mailbox", "key-2", "{}", 0);
    when(outboxService.fetchPendingBatch(50)).thenReturn(List.of(event));
    when(kafkaTemplate.send("teams.mailbox", "key-2", "{}"))
        .thenReturn(CompletableFuture.failedFuture(new RuntimeException("broker unavailable")));
    when(outboxService.markRetryOrDead(eq(event.getId()), eq(0), eq(3), anyString()))
        .thenReturn(OutboxStatus.PENDING);

    OutboxRelay.RelayResult result = outboxRelay.relayBatch();

    assertThat(result).isEqualTo(new OutboxRelay.RelayResult(1, 0, 1, 0));
    verify(outboxService, never()).markSent(anyString());
    verify(outboxService).markRetryOrDead(eq(event.getId()), eq(0), eq(3), anyString());
  }

  @Test
  void shouldMarkDeadWhenKafkaSendFailsAtMaxRetries() {
    OutboxEventEntity event = buildEvent(IdGenerator.nextId(), "teams.mailbox", "key-3", "{}", 2);
    when(outboxService.fetchPendingBatch(50)).thenReturn(List.of(event));
    when(kafkaTemplate.send("teams.mailbox", "key-3", "{}"))
        .thenReturn(CompletableFuture.failedFuture(new RuntimeException("network down")));
    when(outboxService.markRetryOrDead(eq(event.getId()), eq(2), eq(3), anyString()))
        .thenReturn(OutboxStatus.DEAD);

    OutboxRelay.RelayResult result = outboxRelay.relayBatch();

    assertThat(result).isEqualTo(new OutboxRelay.RelayResult(1, 0, 0, 1));
    verify(outboxService).markRetryOrDead(eq(event.getId()), eq(2), eq(3), anyString());
  }

  @Test
  @SuppressWarnings("unchecked")
  void shouldProcessMixedBatchIndependently() {
    OutboxEventEntity okEvent =
        buildEvent(IdGenerator.nextId(), "teams.mailbox", "k1", "{\"a\":1}", 0);
    OutboxEventEntity retryEvent =
        buildEvent(IdGenerator.nextId(), "teams.mailbox", "k2", "{\"a\":2}", 0);
    OutboxEventEntity deadEvent =
        buildEvent(IdGenerator.nextId(), "teams.mailbox", "k3", "{\"a\":3}", 2);

    when(outboxService.fetchPendingBatch(10)).thenReturn(List.of(okEvent, retryEvent, deadEvent));
    when(kafkaTemplate.send("teams.mailbox", "k1", "{\"a\":1}"))
        .thenReturn(CompletableFuture.completedFuture(mock(SendResult.class)));
    when(kafkaTemplate.send("teams.mailbox", "k2", "{\"a\":2}"))
        .thenReturn(CompletableFuture.failedFuture(new RuntimeException("transient")));
    when(kafkaTemplate.send("teams.mailbox", "k3", "{\"a\":3}"))
        .thenReturn(CompletableFuture.failedFuture(new RuntimeException("permanent")));
    when(outboxService.markRetryOrDead(eq(retryEvent.getId()), eq(0), eq(3), anyString()))
        .thenReturn(OutboxStatus.PENDING);
    when(outboxService.markRetryOrDead(eq(deadEvent.getId()), eq(2), eq(3), anyString()))
        .thenReturn(OutboxStatus.DEAD);

    OutboxRelay.RelayResult result = outboxRelay.relayBatch(10);

    assertThat(result).isEqualTo(new OutboxRelay.RelayResult(3, 1, 1, 1));
    verify(outboxService).markSent(okEvent.getId());
    verify(outboxService).markRetryOrDead(eq(retryEvent.getId()), eq(0), eq(3), anyString());
    verify(outboxService).markRetryOrDead(eq(deadEvent.getId()), eq(2), eq(3), anyString());
  }

  @Test
  void shouldNotHardcodeScheduledAnnotation() {
    for (Method method : OutboxRelay.class.getDeclaredMethods()) {
      assertThat(method.isAnnotationPresent(Scheduled.class)).isFalse();
    }
  }

  private static OutboxEventEntity buildEvent(
      String id, String topic, String partitionKey, String payload, int attempts) {
    OutboxEventEntity entity = new OutboxEventEntity();
    entity.setId(id);
    entity.setTopic(topic);
    entity.setPartitionKey(partitionKey);
    entity.setEventType("mailbox.ready");
    entity.setPayload(payload);
    entity.setStatus(OutboxStatus.PENDING.name());
    entity.setAttempts(attempts);
    return entity;
  }
}

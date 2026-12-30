package com.cimi.teams.ops.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cimi.teams.ops.api.DeadLetterDto;
import com.cimi.teams.ops.api.OpsHealthSummaryDto;
import com.cimi.teams.ops.api.RecordDeadLetterCommand;
import com.cimi.teams.ops.domain.DeadLetterPolicy;
import com.cimi.teams.ops.infrastructure.DeadLetterEntity;
import com.cimi.teams.ops.infrastructure.DeadLetterMapper;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** {@link OpsApplicationService} 单元测试。 */
@ExtendWith(MockitoExtension.class)
class OpsApplicationServiceTest {

  @Mock private DeadLetterMapper deadLetterMapper;

  @Mock private org.springframework.kafka.core.KafkaTemplate<String, String> kafka;
  @Mock private com.cimi.teams.audit.api.AuditFacade audit;
  private OpsApplicationService service;

  @BeforeEach
  void setUp() {
    service = new OpsApplicationService(deadLetterMapper, kafka, audit);
  }

  @Test
  void recordDeadLetterInsertsNewAndUpdatesExistingIdempotently() {
    when(deadLetterMapper.selectOne(any())).thenReturn(null);
    when(deadLetterMapper.insert(any(DeadLetterEntity.class))).thenReturn(1);

    DeadLetterDto created =
        service.recordDeadLetter(
            new RecordDeadLetterCommand(
                "router-consumer",
                "teams.im.events",
                0,
                42L,
                "conv-1",
                "evt-1",
                "{}",
                "timeout",
                1));

    assertThat(created.status()).isEqualTo("NEW");
    assertThat(created.attempts()).isEqualTo(1);
    verify(deadLetterMapper).insert(any(DeadLetterEntity.class));

    DeadLetterEntity existing = new DeadLetterEntity();
    existing.setId("dlt-1");
    existing.setConsumer("router-consumer");
    existing.setTopic("teams.im.events");
    existing.setPartitionNo(0);
    existing.setOffsetNo(42L);
    existing.setAttempts(1);
    existing.setStatus("NEW");
    when(deadLetterMapper.selectOne(any())).thenReturn(existing);
    when(deadLetterMapper.updateById(any(DeadLetterEntity.class))).thenReturn(1);

    DeadLetterDto retried =
        service.recordDeadLetter(
            new RecordDeadLetterCommand(
                "router-consumer",
                "teams.im.events",
                0,
                42L,
                "conv-1",
                "evt-1",
                "{}",
                "retry-fail",
                1));
    assertThat(retried.attempts()).isEqualTo(2);
    assertThat(retried.errorMessage()).isEqualTo("retry-fail");
  }

  @Test
  void markDeadLetterResolvedTransitionsNewToTerminalAndRejectsConflictingTerminal() {
    DeadLetterEntity entity = new DeadLetterEntity();
    entity.setId("dlt-1");
    entity.setConsumer("router-consumer");
    entity.setTopic("teams.im.events");
    entity.setPartitionNo(0);
    entity.setOffsetNo(10L);
    entity.setAttempts(3);
    entity.setStatus("NEW");
    when(deadLetterMapper.lock("dlt-1")).thenReturn(entity);
    when(deadLetterMapper.updateById(any(DeadLetterEntity.class))).thenReturn(1);

    DeadLetterDto resolved = service.markDeadLetterResolved("dlt-1", "u-ops");
    assertThat(resolved.status()).isEqualTo("RESOLVED");
    assertThat(resolved.handledBy()).isEqualTo("u-ops");
    assertThat(resolved.handledAt()).isNotNull();

    // Idempotent same terminal status succeeds
    DeadLetterDto idempotent = service.markDeadLetterResolved("dlt-1", "RESOLVED", "u-ops");
    assertThat(idempotent.status()).isEqualTo("RESOLVED");

    // Conflicting terminal status rejected
    assertThatThrownBy(() -> service.markDeadLetterResolved("dlt-1", "IGNORED", "u-ops"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4091);
  }

  @Test
  void listDeadLettersAndHealthSummaryWork() {
    DeadLetterEntity e = new DeadLetterEntity();
    e.setId("dlt-1");
    e.setConsumer("c1");
    e.setTopic("t1");
    e.setPartitionNo(0);
    e.setOffsetNo(1L);
    e.setAttempts(1);
    e.setStatus("NEW");
    when(deadLetterMapper.selectList(any())).thenReturn(List.of(e));

    List<DeadLetterDto> list = service.listDeadLetters("NEW", "t1", 20);
    assertThat(list).hasSize(1);

    when(deadLetterMapper.selectCount(any())).thenReturn(2L, 3L, 1L, 0L);
    OpsHealthSummaryDto summary = service.getHealthSummary();
    assertThat(summary.status()).isEqualTo(DeadLetterPolicy.HEALTH_STATUS_DEGRADED);
    assertThat(summary.newDeadLetterCount()).isEqualTo(2L);
    assertThat(summary.resolvedDeadLetterCount()).isEqualTo(4L);
    assertThat(summary.ignoredDeadLetterCount()).isEqualTo(0L);
    assertThat(summary.totalDeadLetterCount()).isEqualTo(6L);
  }

  @Test
  void failedSendKeepsOriginalAndAudits() {
    var entity = new DeadLetterEntity();
    entity.setId("fail");
    entity.setTopic("test");
    entity.setPartitionNo(0);
    entity.setMessageKey("k");
    entity.setPayload("{}");
    entity.setStatus("NEW");
    when(deadLetterMapper.lock("fail")).thenReturn(entity);
    when(kafka.send("test", 0, "k", "{}"))
        .thenReturn(
            java.util.concurrent.CompletableFuture.failedFuture(new IllegalStateException()));
    assertThatThrownBy(() -> service.markDeadLetterResolved("fail", "REPLAYED", "ops"))
        .isInstanceOf(BizException.class);
    assertThat(entity.getStatus()).isEqualTo("NEW");
    verify(audit).record(org.mockito.ArgumentMatchers.argThat(a -> a.result().equals("FAILED")));
  }
}

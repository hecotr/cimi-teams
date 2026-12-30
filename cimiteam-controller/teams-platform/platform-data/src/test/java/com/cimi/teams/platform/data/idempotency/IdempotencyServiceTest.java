package com.cimi.teams.platform.data.idempotency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class IdempotencyServiceTest {

  private static final ZoneId BEIJING_ZONE = ZoneId.of("Asia/Shanghai");
  private static final Instant FIXED_INSTANT = Instant.parse("2026-12-12T04:00:00Z");
  private static final LocalDateTime FIXED_NOW =
      LocalDateTime.ofInstant(FIXED_INSTANT, BEIJING_ZONE);

  private IdempotencyRecordMapper mapper;
  private IdempotencyService service;

  @BeforeEach
  void setUp() {
    mapper = mock(IdempotencyRecordMapper.class);
    service = new IdempotencyService(mapper, Clock.fixed(FIXED_INSTANT, BEIJING_ZONE));
  }

  @Test
  void checkAndAcquireInsertsProcessingRecordWhenKeyIsNew() {
    when(mapper.selectOne(any())).thenReturn(null);
    when(mapper.insertIfAbsent(any())).thenReturn(1);
    String hash = IdempotencyService.computeRequestHash("{\"title\":\"task-1\"}");

    IdempotencyCheckResult result = service.checkAndAcquire("idem-key-1", "user-1", hash);

    assertThat(result.outcome()).isEqualTo(IdempotencyCheckResult.Outcome.ACQUIRED);
    ArgumentCaptor<IdempotencyRecordEntity> captor =
        ArgumentCaptor.forClass(IdempotencyRecordEntity.class);
    verify(mapper).insertIfAbsent(captor.capture());
    IdempotencyRecordEntity inserted = captor.getValue();
    assertThat(inserted.getIdemKey()).isEqualTo("idem-key-1");
    assertThat(inserted.getPrincipalId()).isEqualTo("user-1");
    assertThat(inserted.getRequestHash()).isEqualTo(hash);
    assertThat(inserted.getStatus()).isEqualTo(IdempotencyStatus.PROCESSING.name());
    assertThat(inserted.getExpiresAt()).isEqualTo(FIXED_NOW.plusHours(24));
  }

  @Test
  void checkAndAcquireReplaysDoneRecordWhenHashMatches() {
    String hash = IdempotencyService.computeRequestHash("{\"a\":1}");
    IdempotencyRecordEntity existing = new IdempotencyRecordEntity();
    existing.setId("rec-1");
    existing.setIdemKey("idem-key-2");
    existing.setPrincipalId("user-1");
    existing.setRequestHash(hash);
    existing.setStatus(IdempotencyStatus.DONE.name());
    existing.setResponseCode(200);
    existing.setResponseBody("{\"code\":\"OK\",\"data\":{\"id\":\"t1\"}}");
    existing.setExpiresAt(FIXED_NOW.plusHours(12));
    when(mapper.selectOne(any())).thenReturn(existing);

    IdempotencyCheckResult result = service.checkAndAcquire("idem-key-2", "user-1", hash);

    assertThat(result.outcome()).isEqualTo(IdempotencyCheckResult.Outcome.REPLAY);
    assertThat(result.record().getResponseCode()).isEqualTo(200);
    assertThat(result.record().getResponseBody())
        .isEqualTo("{\"code\":\"OK\",\"data\":{\"id\":\"t1\"}}");
  }

  @Test
  void checkAndAcquireReturnsInProgressWhenProcessingRecordHashMatches() {
    String hash = IdempotencyService.computeRequestHash("{\"a\":1}");
    IdempotencyRecordEntity existing = new IdempotencyRecordEntity();
    existing.setIdemKey("idem-key-3");
    existing.setPrincipalId("user-1");
    existing.setRequestHash(hash);
    existing.setStatus(IdempotencyStatus.PROCESSING.name());
    existing.setExpiresAt(FIXED_NOW.plusHours(12));
    when(mapper.selectOne(any())).thenReturn(existing);

    IdempotencyCheckResult result = service.checkAndAcquire("idem-key-3", "user-1", hash);

    assertThat(result.outcome()).isEqualTo(IdempotencyCheckResult.Outcome.IN_PROGRESS);
  }

  @Test
  void checkAndAcquireThrowsCommon4092WhenSameKeyUsedWithDifferentRequestHash() {
    IdempotencyRecordEntity existing = new IdempotencyRecordEntity();
    existing.setIdemKey("idem-key-4");
    existing.setPrincipalId("user-1");
    existing.setRequestHash(IdempotencyService.computeRequestHash("{\"a\":1}"));
    existing.setStatus(IdempotencyStatus.DONE.name());
    existing.setExpiresAt(FIXED_NOW.plusHours(12));
    when(mapper.selectOne(any())).thenReturn(existing);

    String differentHash = IdempotencyService.computeRequestHash("{\"a\":2}");

    assertThatThrownBy(() -> service.checkAndAcquire("idem-key-4", "user-1", differentHash))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex -> {
              BizException biz = (BizException) ex;
              assertThat(biz.getErrorCode()).isEqualTo(CommonErrorCode.COMMON_4092);
              assertThat(biz.getHttpStatus()).isEqualTo(409);
            });
  }

  @Test
  void checkAndAcquireReplacesExpiredRecord() {
    IdempotencyRecordEntity expired = new IdempotencyRecordEntity();
    expired.setId("expired-rec-1");
    expired.setIdemKey("idem-key-5");
    expired.setPrincipalId("user-1");
    expired.setRequestHash("old-hash");
    expired.setStatus(IdempotencyStatus.DONE.name());
    expired.setExpiresAt(FIXED_NOW.minusMinutes(1));
    when(mapper.selectOne(any())).thenReturn(expired);
    when(mapper.insertIfAbsent(any())).thenReturn(1);

    String newHash = IdempotencyService.computeRequestHash("{\"new\":true}");
    IdempotencyCheckResult result =
        service.checkAndAcquire("idem-key-5", "user-1", newHash, Duration.ofHours(6));

    verify(mapper).deleteById("expired-rec-1");
    assertThat(result.outcome()).isEqualTo(IdempotencyCheckResult.Outcome.ACQUIRED);
    assertThat(result.record().getExpiresAt()).isEqualTo(FIXED_NOW.plusHours(6));
  }

  @Test
  void checkAndAcquireReplaysConcurrentWinnerWithoutAbortingTransaction() {
    String hash = IdempotencyService.computeRequestHash("{\"concurrent\":1}");
    IdempotencyRecordEntity concurrent = new IdempotencyRecordEntity();
    concurrent.setIdemKey("idem-key-6");
    concurrent.setPrincipalId("user-1");
    concurrent.setRequestHash(hash);
    concurrent.setStatus(IdempotencyStatus.DONE.name());
    concurrent.setResponseCode(201);
    concurrent.setResponseBody("{\"code\":\"OK\"}");
    concurrent.setExpiresAt(FIXED_NOW.plusHours(24));

    when(mapper.selectOne(any())).thenReturn(null).thenReturn(concurrent);
    when(mapper.insertIfAbsent(any())).thenReturn(0);

    IdempotencyCheckResult result = service.checkAndAcquire("idem-key-6", "user-1", hash);

    assertThat(result.outcome()).isEqualTo(IdempotencyCheckResult.Outcome.REPLAY);
    assertThat(result.record().getResponseCode()).isEqualTo(201);
  }

  @Test
  void checkAndAcquireReturnsRetryableConflictWhenConcurrentWriterReleasedKey() {
    when(mapper.selectOne(any())).thenReturn(null);
    when(mapper.insertIfAbsent(any())).thenReturn(0);

    assertThatThrownBy(() -> service.checkAndAcquire("racing-key", "user-1", "same-request"))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4091);
  }

  @Test
  void checkAndAcquireRejectsOverlongOrBlankIdempotencyKey() {
    String hash = IdempotencyService.computeRequestHash("body");
    String overlongKey = "k".repeat(129);

    assertThatThrownBy(() -> service.checkAndAcquire(" ", "user-1", hash))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);

    assertThatThrownBy(() -> service.checkAndAcquire(overlongKey, "user-1", hash))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }

  @Test
  void completeUpdatesRecordToDone() {
    when(mapper.update(any(), any())).thenReturn(1);

    service.complete("idem-key-7", "user-1", 200, "{\"code\":\"OK\"}");

    verify(mapper).update(any(), any());
  }

  @Test
  void computeRequestHashProduces64CharLowercaseSha256Hex() {
    String hash1 = IdempotencyService.computeRequestHash("hello-teams");
    String hash2 = IdempotencyService.computeRequestHash("hello-teams");

    assertThat(hash1).hasSize(64).matches("^[0-9a-f]{64}$").isEqualTo(hash2);
  }
}

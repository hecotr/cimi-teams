package com.cimi.teams.platform.scheduler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

/** {@link RedissonDistributedLockService} 单元测试。 */
class RedissonDistributedLockServiceTest {

  private static final String LOCK_KEY = "teams:lock:mailbox:mb-001";
  private static final Duration WAIT_TIME = Duration.ofSeconds(1);
  private static final Duration LEASE_TIME = Duration.ofSeconds(10);

  private RedissonClient redissonClient;
  private RLock lock;
  private DistributedLockService lockService;

  @BeforeEach
  void setUp() {
    redissonClient = mock(RedissonClient.class);
    lock = mock(RLock.class);
    when(redissonClient.getLock(LOCK_KEY)).thenReturn(lock);
    lockService = new RedissonDistributedLockService(redissonClient);
  }

  @Test
  void executeWithLockShouldAcquireExecuteAndUnlockSafely() throws InterruptedException {
    when(lock.tryLock(WAIT_TIME.toMillis(), LEASE_TIME.toMillis(), TimeUnit.MILLISECONDS))
        .thenReturn(true);
    when(lock.isHeldByCurrentThread()).thenReturn(true);

    String result = lockService.executeWithLock(LOCK_KEY, WAIT_TIME, LEASE_TIME, () -> "ok");

    assertThat(result).isEqualTo("ok");
    verify(lock).tryLock(WAIT_TIME.toMillis(), LEASE_TIME.toMillis(), TimeUnit.MILLISECONDS);
    verify(lock).isHeldByCurrentThread();
    verify(lock).unlock();
  }

  @Test
  void executeWithLockShouldAllowNullReturnValueWithoutThrowingConflict()
      throws InterruptedException {
    when(lock.tryLock(WAIT_TIME.toMillis(), LEASE_TIME.toMillis(), TimeUnit.MILLISECONDS))
        .thenReturn(true);
    when(lock.isHeldByCurrentThread()).thenReturn(true);

    String result = lockService.executeWithLock(LOCK_KEY, WAIT_TIME, LEASE_TIME, () -> null);

    assertThat(result).isNull();
    verify(lock).unlock();
  }

  @Test
  void executeWithLockShouldThrowConflictBizExceptionWhenLockNotAcquired()
      throws InterruptedException {
    when(lock.tryLock(WAIT_TIME.toMillis(), LEASE_TIME.toMillis(), TimeUnit.MILLISECONDS))
        .thenReturn(false);
    AtomicBoolean executed = new AtomicBoolean(false);

    assertThatThrownBy(
            () ->
                lockService.executeWithLock(
                    LOCK_KEY,
                    WAIT_TIME,
                    LEASE_TIME,
                    () -> {
                      executed.set(true);
                      return "never";
                    }))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex -> {
              BizException biz = (BizException) ex;
              assertThat(biz.getErrorCode()).isEqualTo(CommonErrorCode.COMMON_4090);
              assertThat(biz.getHttpStatus()).isEqualTo(409);
            });

    assertThat(executed).isFalse();
    verify(lock, never()).unlock();
  }

  @Test
  void executeWithLockShouldUnlockEvenWhenActionThrows() throws InterruptedException {
    when(lock.tryLock(WAIT_TIME.toMillis(), LEASE_TIME.toMillis(), TimeUnit.MILLISECONDS))
        .thenReturn(true);
    when(lock.isHeldByCurrentThread()).thenReturn(true);

    assertThatThrownBy(
            () ->
                lockService.executeWithLock(
                    LOCK_KEY,
                    WAIT_TIME,
                    LEASE_TIME,
                    () -> {
                      throw new IllegalStateException("boom");
                    }))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("boom");

    verify(lock).isHeldByCurrentThread();
    verify(lock).unlock();
  }

  @Test
  void executeWithLockShouldSkipUnlockWhenLockIsNoLongerHeldByCurrentThread()
      throws InterruptedException {
    when(lock.tryLock(WAIT_TIME.toMillis(), LEASE_TIME.toMillis(), TimeUnit.MILLISECONDS))
        .thenReturn(true);
    when(lock.isHeldByCurrentThread()).thenReturn(false);

    String result = lockService.executeWithLock(LOCK_KEY, WAIT_TIME, LEASE_TIME, () -> "done");

    assertThat(result).isEqualTo("done");
    verify(lock).isHeldByCurrentThread();
    verify(lock, never()).unlock();
  }

  @Test
  void executeWithLockShouldRestoreInterruptFlagOnInterruptedException()
      throws InterruptedException {
    when(lock.tryLock(anyLong(), anyLong(), any(TimeUnit.class)))
        .thenThrow(new InterruptedException("interrupted"));

    try {
      assertThatThrownBy(
              () -> lockService.executeWithLock(LOCK_KEY, WAIT_TIME, LEASE_TIME, () -> "never"))
          .isInstanceOf(BizException.class)
          .satisfies(
              ex ->
                  assertThat(((BizException) ex).getErrorCode())
                      .isEqualTo(CommonErrorCode.COMMON_5000));
      assertThat(Thread.currentThread().isInterrupted()).isTrue();
    } finally {
      Thread.interrupted();
    }
    verify(lock, never()).unlock();
  }

  @Test
  void tryExecuteWithLockShouldReturnResultWhenAcquired() throws InterruptedException {
    when(lock.tryLock(WAIT_TIME.toMillis(), LEASE_TIME.toMillis(), TimeUnit.MILLISECONDS))
        .thenReturn(true);
    when(lock.isHeldByCurrentThread()).thenReturn(true);

    Optional<Integer> result =
        lockService.tryExecuteWithLock(LOCK_KEY, WAIT_TIME, LEASE_TIME, () -> 42);

    assertThat(result).contains(42);
    verify(lock).unlock();
  }

  @Test
  void tryExecuteWithLockShouldReturnEmptyWhenLockNotAcquired() throws InterruptedException {
    when(lock.tryLock(WAIT_TIME.toMillis(), LEASE_TIME.toMillis(), TimeUnit.MILLISECONDS))
        .thenReturn(false);
    AtomicBoolean executed = new AtomicBoolean(false);

    Optional<String> result =
        lockService.tryExecuteWithLock(
            LOCK_KEY,
            WAIT_TIME,
            LEASE_TIME,
            () -> {
              executed.set(true);
              return "never";
            });

    assertThat(result).isEmpty();
    assertThat(executed).isFalse();
    verify(lock, never()).unlock();
  }

  @Test
  void tryExecuteWithLockShouldRestoreInterruptFlagAndReturnEmpty() throws InterruptedException {
    when(lock.tryLock(anyLong(), anyLong(), any(TimeUnit.class)))
        .thenThrow(new InterruptedException("interrupted"));

    try {
      Optional<String> result =
          lockService.tryExecuteWithLock(LOCK_KEY, WAIT_TIME, LEASE_TIME, () -> "never");
      assertThat(result).isEmpty();
      assertThat(Thread.currentThread().isInterrupted()).isTrue();
    } finally {
      Thread.interrupted();
    }
    verify(lock, never()).unlock();
  }

  @Test
  void shouldRejectInvalidArguments() {
    assertThatThrownBy(() -> lockService.executeWithLock(" ", WAIT_TIME, LEASE_TIME, () -> "x"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                lockService.executeWithLock(LOCK_KEY, Duration.ofMillis(-1), LEASE_TIME, () -> "x"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () -> lockService.executeWithLock(LOCK_KEY, WAIT_TIME, Duration.ZERO, () -> "x"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> lockService.executeWithLock(LOCK_KEY, WAIT_TIME, LEASE_TIME, null))
        .isInstanceOf(NullPointerException.class);
  }
}

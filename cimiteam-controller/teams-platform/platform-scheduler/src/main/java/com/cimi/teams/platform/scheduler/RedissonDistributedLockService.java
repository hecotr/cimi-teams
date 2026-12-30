package com.cimi.teams.platform.scheduler;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 基于 Redisson {@link RLock} 的分布式锁服务实现。
 *
 * <p>严格遵循以下安全约束：
 *
 * <ul>
 *   <li>未获取到锁时，{@link #executeWithLock} 抛出 {@link CommonErrorCode#COMMON_4090} 业务异常，{@link
 *       #tryExecuteWithLock} 返回 {@link Optional#empty()}。
 *   <li>释放锁前严格校验 {@link RLock#isHeldByCurrentThread()}，避免租约过期后误删其他实例持有的锁。
 *   <li>捕获 {@link InterruptedException} 后立即恢复当前线程中断标志（{@code Thread.currentThread().interrupt()}）。
 * </ul>
 */
public class RedissonDistributedLockService implements DistributedLockService {

  private static final Logger log = LoggerFactory.getLogger(RedissonDistributedLockService.class);
  private static final String DETAIL_LOCK_KEY = "lockKey";

  private final RedissonClient redissonClient;

  /**
   * 构造基于 Redisson 的分布式锁服务。
   *
   * @param redissonClient Redisson 客户端，不能为空
   */
  public RedissonDistributedLockService(RedissonClient redissonClient) {
    this.redissonClient = Objects.requireNonNull(redissonClient, "redissonClient must not be null");
  }

  @Override
  public <T> T executeWithLock(
      String lockKey, Duration waitTime, Duration leaseTime, Supplier<T> action) {
    validateArguments(lockKey, waitTime, leaseTime, action);
    RLock lock = redissonClient.getLock(lockKey);
    boolean acquired = tryAcquire(lock, lockKey, waitTime, leaseTime, true);
    if (!acquired) {
      throw new BizException(
          CommonErrorCode.COMMON_4090, "资源正被其他操作占用，请稍后重试", Map.of(DETAIL_LOCK_KEY, lockKey));
    }
    try {
      return action.get();
    } finally {
      releaseSafely(lock, lockKey);
    }
  }

  @Override
  public <T> Optional<T> tryExecuteWithLock(
      String lockKey, Duration waitTime, Duration leaseTime, Supplier<T> action) {
    validateArguments(lockKey, waitTime, leaseTime, action);
    RLock lock = redissonClient.getLock(lockKey);
    boolean acquired = tryAcquire(lock, lockKey, waitTime, leaseTime, false);
    if (!acquired) {
      return Optional.empty();
    }
    try {
      return Optional.ofNullable(action.get());
    } finally {
      releaseSafely(lock, lockKey);
    }
  }

  private boolean tryAcquire(
      RLock lock, String lockKey, Duration waitTime, Duration leaseTime, boolean throwOnInterrupt) {
    try {
      return lock.tryLock(waitTime.toMillis(), leaseTime.toMillis(), TimeUnit.MILLISECONDS);
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      log.warn("Interrupted while acquiring distributed lock, lockKey={}", lockKey, ex);
      if (throwOnInterrupt) {
        throw new BizException(
            CommonErrorCode.COMMON_5000, "获取分布式锁过程被中断", Map.of(DETAIL_LOCK_KEY, lockKey), ex);
      }
      return false;
    }
  }

  private void releaseSafely(RLock lock, String lockKey) {
    try {
      if (lock.isHeldByCurrentThread()) {
        lock.unlock();
      } else {
        log.warn(
            "Skip unlocking because lock is no longer held by current thread, lockKey={}", lockKey);
      }
    } catch (RuntimeException ex) {
      log.warn("Failed to release distributed lock, lockKey={}", lockKey, ex);
    }
  }

  private void validateArguments(
      String lockKey, Duration waitTime, Duration leaseTime, Supplier<?> action) {
    if (lockKey == null || lockKey.isBlank()) {
      throw new IllegalArgumentException("lockKey must not be blank");
    }
    Objects.requireNonNull(waitTime, "waitTime must not be null");
    if (waitTime.isNegative()) {
      throw new IllegalArgumentException("waitTime must not be negative");
    }
    Objects.requireNonNull(leaseTime, "leaseTime must not be null");
    if (leaseTime.isNegative() || leaseTime.isZero()) {
      throw new IllegalArgumentException("leaseTime must be positive");
    }
    Objects.requireNonNull(action, "action must not be null");
  }
}

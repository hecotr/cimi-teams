package com.cimi.teams.platform.scheduler;

import java.time.Duration;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * 分布式短租约锁服务契约。
 *
 * <p>面向跨实例短时互斥场景（如缓存刷新、短租约保护、幂等防并发）；强一致业务场景（如 Mailbox 领取）仍应以数据库行锁与 {@code fencing_token} 为准。
 */
public interface DistributedLockService {

  /**
   * 获取指定键的分布式锁并执行目标逻辑；若在等待时间内未获取到锁，则抛出冲突业务异常（{@code COMMON_4090}）。
   *
   * @param lockKey 分布式锁键名，不能为空白
   * @param waitTime 获取锁最大等待时长，不能为负数
   * @param leaseTime 锁租约时长，必须为正数
   * @param action 获取锁后执行的业务逻辑，不能为空
   * @param <T> 业务逻辑返回值类型
   * @return 业务逻辑返回值（允许为 {@code null}）
   */
  <T> T executeWithLock(String lockKey, Duration waitTime, Duration leaseTime, Supplier<T> action);

  /**
   * 尝试获取指定键的分布式锁并执行目标逻辑；若在等待时间内未获取到锁，则返回 {@link Optional#empty()}。
   *
   * @param lockKey 分布式锁键名，不能为空白
   * @param waitTime 获取锁最大等待时长，不能为负数
   * @param leaseTime 锁租约时长，必须为正数
   * @param action 获取锁后执行的业务逻辑，不能为空
   * @param <T> 业务逻辑返回值类型
   * @return 获取锁并执行成功时返回包含结果的 {@link Optional}，未获取到锁或结果为 {@code null} 时返回 {@link Optional#empty()}
   */
  <T> Optional<T> tryExecuteWithLock(
      String lockKey, Duration waitTime, Duration leaseTime, Supplier<T> action);
}

package com.cimi.teams.platform.scheduler;

import org.redisson.api.RedissonClient;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * 分布式锁服务自动装配。
 *
 * <p>当 Spring 容器中存在 {@link RedissonClient} 时，自动装配默认 {@link RedissonDistributedLockService}。
 */
@AutoConfiguration
@ConditionalOnClass(RedissonClient.class)
@ConditionalOnBean(RedissonClient.class)
public class DistributedLockAutoConfiguration {

  /**
   * 注册基于 Redisson 的分布式锁服务。
   *
   * @param redissonClient Redisson 客户端
   * @return 分布式锁服务实例
   */
  @Bean
  @ConditionalOnMissingBean(DistributedLockService.class)
  public DistributedLockService distributedLockService(RedissonClient redissonClient) {
    return new RedissonDistributedLockService(redissonClient);
  }
}

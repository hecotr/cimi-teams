package com.cimi.teams.platform.scheduler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import javax.sql.DataSource;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** {@link ShedLockAutoConfiguration} 与 {@link DistributedLockAutoConfiguration} 自动装配测试。 */
class ShedLockAutoConfigurationTest {

  private final ApplicationContextRunner contextRunner =
      new ApplicationContextRunner()
          .withConfiguration(
              AutoConfigurations.of(
                  ShedLockAutoConfiguration.class, DistributedLockAutoConfiguration.class));

  @Test
  void shouldRegisterJdbcTemplateLockProviderWhenDataSourcePresent() {
    contextRunner
        .withBean(DataSource.class, () -> mock(DataSource.class))
        .run(
            context -> {
              assertThat(context).hasSingleBean(LockProvider.class);
              assertThat(context.getBean(LockProvider.class))
                  .isInstanceOf(JdbcTemplateLockProvider.class);
            });
  }

  @Test
  void shouldNotRegisterLockProviderWhenDataSourceAbsent() {
    contextRunner.run(context -> assertThat(context).doesNotHaveBean(LockProvider.class));
  }

  @Test
  void shouldRegisterDistributedLockServiceWhenRedissonClientPresent() {
    contextRunner
        .withBean(RedissonClient.class, () -> mock(RedissonClient.class))
        .run(
            context -> {
              assertThat(context).hasSingleBean(DistributedLockService.class);
              assertThat(context.getBean(DistributedLockService.class))
                  .isInstanceOf(RedissonDistributedLockService.class);
            });
  }

  @Test
  void shouldNotRegisterDistributedLockServiceWhenRedissonClientAbsent() {
    contextRunner.run(context -> assertThat(context).doesNotHaveBean(DistributedLockService.class));
  }
}

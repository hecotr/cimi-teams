package com.cimi.teams.platform.scheduler;

import javax.sql.DataSource;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * ShedLock 单活调度锁自动装配。
 *
 * <p>在存在 {@link DataSource} 时自动注册基于 {@code shedlock} 表的 {@link
 * JdbcTemplateLockProvider}，并使用数据库时间（DB Time / UTC）消除多实例时钟漂移风险；默认最大持锁时长为 5 分钟（{@code PT5M}）。
 */
@AutoConfiguration
@ConditionalOnClass({LockProvider.class, JdbcTemplateLockProvider.class, JdbcTemplate.class})
@ConditionalOnBean(DataSource.class)
@EnableSchedulerLock(defaultLockAtMostFor = ShedLockAutoConfiguration.DEFAULT_LOCK_AT_MOST_FOR)
public class ShedLockAutoConfiguration {

  /** ShedLock 数据库表名。 */
  public static final String SHEDLOCK_TABLE_NAME = "shedlock";

  /** 默认最大持锁时长（ISO-8601 Duration：5 分钟）。 */
  public static final String DEFAULT_LOCK_AT_MOST_FOR = "PT5M";

  /**
   * 注册基于 {@link JdbcTemplate} 与数据库时间的 ShedLock {@link LockProvider}。
   *
   * @param dataSource 数据源
   * @return JDBC 模板锁提供器
   */
  @Bean
  @ConditionalOnMissingBean(LockProvider.class)
  public LockProvider lockProvider(DataSource dataSource) {
    return new JdbcTemplateLockProvider(
        JdbcTemplateLockProvider.Configuration.builder()
            .withJdbcTemplate(new JdbcTemplate(dataSource))
            .withTableName(SHEDLOCK_TABLE_NAME)
            .usingDbTime()
            .build());
  }
}

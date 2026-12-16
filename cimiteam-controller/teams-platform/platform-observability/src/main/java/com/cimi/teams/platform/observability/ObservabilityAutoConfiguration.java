package com.cimi.teams.platform.observability;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * 平台可观测性自动装配。
 *
 * <p>当容器存在 Micrometer {@link MeterRegistry} 时，自动注册 {@link TeamsMetrics} 统一指标封装器。
 */
@AutoConfiguration
@ConditionalOnClass(MeterRegistry.class)
public class ObservabilityAutoConfiguration {

  /**
   * 注册统一指标封装器 {@link TeamsMetrics}。
   *
   * @param meterRegistry Micrometer 指标注册表
   * @return 统一指标封装器
   */
  @Bean
  @ConditionalOnBean(MeterRegistry.class)
  @ConditionalOnMissingBean(TeamsMetrics.class)
  public TeamsMetrics teamsMetrics(MeterRegistry meterRegistry) {
    return new TeamsMetrics(meterRegistry);
  }
}

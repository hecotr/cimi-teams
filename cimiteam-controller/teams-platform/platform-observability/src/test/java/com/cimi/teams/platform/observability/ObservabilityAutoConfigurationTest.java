package com.cimi.teams.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** {@link ObservabilityAutoConfiguration} 自动装配测试。 */
class ObservabilityAutoConfigurationTest {

  private final ApplicationContextRunner contextRunner =
      new ApplicationContextRunner()
          .withConfiguration(AutoConfigurations.of(ObservabilityAutoConfiguration.class));

  @Test
  void shouldRegisterTeamsMetricsWhenMeterRegistryPresent() {
    contextRunner
        .withBean(MeterRegistry.class, SimpleMeterRegistry::new)
        .run(
            context -> {
              assertThat(context).hasSingleBean(TeamsMetrics.class);
              assertThat(context.getBean(TeamsMetrics.class)).isNotNull();
            });
  }

  @Test
  void shouldNotRegisterTeamsMetricsWhenMeterRegistryAbsent() {
    contextRunner.run(context -> assertThat(context).doesNotHaveBean(TeamsMetrics.class));
  }

  @Test
  void shouldBackOffWhenCustomTeamsMetricsBeanExists() {
    SimpleMeterRegistry registry = new SimpleMeterRegistry();
    TeamsMetrics custom = new TeamsMetrics(registry);
    contextRunner
        .withBean(MeterRegistry.class, () -> registry)
        .withBean(TeamsMetrics.class, () -> custom)
        .run(
            context -> {
              assertThat(context).hasSingleBean(TeamsMetrics.class);
              assertThat(context.getBean(TeamsMetrics.class)).isSameAs(custom);
            });
  }
}

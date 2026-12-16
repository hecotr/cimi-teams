package com.cimi.teams.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

class TeamsRoleConditionTest {

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner().withUserConfiguration(GatewayOnly.class);

  @Test
  void enablesComponentWhenRoleUnset() {
    runner.run(context -> assertThat(context).hasBean("gatewayEndpoint"));
  }

  @Test
  void enablesComponentForAll() {
    runner
        .withPropertyValues("teams.roles=all")
        .run(context -> assertThat(context).hasBean("gatewayEndpoint"));
  }

  @Test
  void enablesComponentWhenRoleListed() {
    runner
        .withPropertyValues("teams.roles=api,gateway")
        .run(context -> assertThat(context).hasBean("gatewayEndpoint"));
  }

  @Test
  void skipsComponentWhenRoleNotListed() {
    runner
        .withPropertyValues("teams.roles=api,core")
        .run(context -> assertThat(context).doesNotHaveBean("gatewayEndpoint"));
  }

  @Test
  void failsStartupOnUnknownRole() {
    runner
        .withPropertyValues("teams.roles=gatway")
        .run(
            context ->
                assertThat(context)
                    .hasFailed()
                    .getFailure()
                    .hasStackTraceContaining("Unknown teams.roles value 'gatway'"));
  }

  @Configuration(proxyBeanMethods = false)
  static class GatewayOnly {

    @Bean
    @ConditionalOnTeamsRole(TeamsRole.GATEWAY)
    String gatewayEndpoint() {
      return "ws";
    }
  }
}

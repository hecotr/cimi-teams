package com.cimi.teams.definition.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** {@link GuardPolicyConfig} 领域值对象参数校验单元测试。 */
class GuardPolicyConfigTest {

  @Test
  void acceptsValidBoundaryValues() {
    GuardPolicyConfig minConfig =
        new GuardPolicyConfig(
            GuardPolicyConfig.MIN_CHAIN_DEPTH,
            GuardPolicyConfig.MIN_PING_PONG_TURNS,
            GuardPolicyConfig.MIN_PING_PONG_WINDOW_SECONDS,
            GuardPolicyConfig.MIN_CONCURRENT_TURNS_PER_TEAM,
            GuardPolicyConfig.MIN_DEBOUNCE_WINDOW_MS);

    assertThat(minConfig.maxChainDepth()).isEqualTo(GuardPolicyConfig.MIN_CHAIN_DEPTH);
    assertThat(minConfig.maxPingPongTurns()).isEqualTo(GuardPolicyConfig.MIN_PING_PONG_TURNS);
    assertThat(minConfig.pingPongWindowSeconds())
        .isEqualTo(GuardPolicyConfig.MIN_PING_PONG_WINDOW_SECONDS);
    assertThat(minConfig.maxConcurrentTurnsPerTeam())
        .isEqualTo(GuardPolicyConfig.MIN_CONCURRENT_TURNS_PER_TEAM);
    assertThat(minConfig.debounceWindowMs()).isEqualTo(GuardPolicyConfig.MIN_DEBOUNCE_WINDOW_MS);

    GuardPolicyConfig maxConfig =
        new GuardPolicyConfig(
            GuardPolicyConfig.MAX_CHAIN_DEPTH_LIMIT,
            GuardPolicyConfig.MAX_PING_PONG_TURNS_LIMIT,
            GuardPolicyConfig.MAX_PING_PONG_WINDOW_SECONDS,
            GuardPolicyConfig.MAX_CONCURRENT_TURNS_PER_TEAM_LIMIT,
            GuardPolicyConfig.MAX_DEBOUNCE_WINDOW_MS);

    assertThat(maxConfig.maxChainDepth()).isEqualTo(GuardPolicyConfig.MAX_CHAIN_DEPTH_LIMIT);
    assertThat(maxConfig.debounceWindowMs()).isEqualTo(GuardPolicyConfig.MAX_DEBOUNCE_WINDOW_MS);
  }

  @Test
  void rejectsOutOfRangeMaxChainDepth() {
    assertThatThrownBy(() -> new GuardPolicyConfig(0, 4, 600, 4, 2000L))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("maxChainDepth");

    assertThatThrownBy(
            () ->
                new GuardPolicyConfig(
                    GuardPolicyConfig.MAX_CHAIN_DEPTH_LIMIT + 1, 4, 600, 4, 2000L))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("maxChainDepth");
  }

  @Test
  void rejectsOutOfRangeMaxPingPongTurns() {
    assertThatThrownBy(() -> new GuardPolicyConfig(6, 0, 600, 4, 2000L))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("maxPingPongTurns");

    assertThatThrownBy(
            () ->
                new GuardPolicyConfig(
                    6, GuardPolicyConfig.MAX_PING_PONG_TURNS_LIMIT + 1, 600, 4, 2000L))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("maxPingPongTurns");
  }

  @Test
  void rejectsOutOfRangePingPongWindowSeconds() {
    assertThatThrownBy(() -> new GuardPolicyConfig(6, 4, 5, 4, 2000L))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("pingPongWindowSeconds");

    assertThatThrownBy(
            () ->
                new GuardPolicyConfig(
                    6, 4, GuardPolicyConfig.MAX_PING_PONG_WINDOW_SECONDS + 1, 4, 2000L))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("pingPongWindowSeconds");
  }

  @Test
  void rejectsOutOfRangeMaxConcurrentTurnsPerTeam() {
    assertThatThrownBy(() -> new GuardPolicyConfig(6, 4, 600, 0, 2000L))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("maxConcurrentTurnsPerTeam");

    assertThatThrownBy(
            () ->
                new GuardPolicyConfig(
                    6, 4, 600, GuardPolicyConfig.MAX_CONCURRENT_TURNS_PER_TEAM_LIMIT + 1, 2000L))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("maxConcurrentTurnsPerTeam");
  }

  @Test
  void rejectsOutOfRangeDebounceWindowMs() {
    assertThatThrownBy(() -> new GuardPolicyConfig(6, 4, 600, 4, -1L))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("debounceWindowMs");

    assertThatThrownBy(
            () ->
                new GuardPolicyConfig(6, 4, 600, 4, GuardPolicyConfig.MAX_DEBOUNCE_WINDOW_MS + 1L))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("debounceWindowMs");
  }
}

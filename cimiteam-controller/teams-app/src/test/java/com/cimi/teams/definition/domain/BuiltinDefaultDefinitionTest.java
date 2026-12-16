package com.cimi.teams.definition.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** {@link BuiltinDefaultDefinition} 与 {@link CollabMode} 单元测试。 */
class BuiltinDefaultDefinitionTest {

  @Test
  void providesPhase1DefaultGuardAndRoutingPolicies() {
    GuardPolicyConfig guard = BuiltinDefaultDefinition.defaultGuardPolicy();
    assertThat(guard.maxChainDepth()).isEqualTo(6);
    assertThat(guard.maxPingPongTurns()).isEqualTo(4);
    assertThat(guard.pingPongWindowSeconds()).isEqualTo(600);
    assertThat(guard.maxConcurrentTurnsPerTeam()).isEqualTo(4);
    assertThat(guard.debounceWindowMs()).isEqualTo(2000L);

    RoutingPolicyConfig routing = BuiltinDefaultDefinition.defaultRoutingPolicy();
    assertThat(routing.explicitMentionEnabled()).isTrue();
    assertThat(routing.leaderDefaultForHumanEnabled()).isTrue();
    assertThat(routing.fastAskDegradedToNormal()).isTrue();

    BuiltinDefaultDefinition.BuiltinDefinitionSpec spec = BuiltinDefaultDefinition.defaultSpec();
    assertThat(spec.definitionId()).isEqualTo(BuiltinDefaultDefinition.DEFAULT_DEFINITION_ID);
    assertThat(spec.versionId()).isEqualTo(BuiltinDefaultDefinition.DEFAULT_VERSION_ID);
    assertThat(spec.versionNo()).isEqualTo(BuiltinDefaultDefinition.DEFAULT_VERSION_NO);
    assertThat(spec.builtin()).isTrue();
    assertThat(spec.status()).isEqualTo(CollabDefinitionStatus.ACTIVE);
    assertThat(spec.mode()).isEqualTo(CollabMode.LEADER_CENTRALIZED);
    assertThat(spec.guardPolicy()).isEqualTo(guard);
    assertThat(spec.routingPolicy()).isEqualTo(routing);
  }

  @Test
  void parsesCollabModesAndLegacyAlias() {
    assertThat(CollabMode.fromCode("LEADER_CENTRALIZED")).isEqualTo(CollabMode.LEADER_CENTRALIZED);
    assertThat(CollabMode.fromCode("CENTRALIZED")).isEqualTo(CollabMode.LEADER_CENTRALIZED);
    assertThat(CollabMode.fromCode("direct")).isEqualTo(CollabMode.DIRECT);
    assertThat(CollabMode.fromCode("STAGED")).isEqualTo(CollabMode.STAGED);
    assertThat(CollabMode.fromCode("ROUNDTABLE")).isEqualTo(CollabMode.ROUNDTABLE);

    assertThatThrownBy(() -> CollabMode.fromCode("UNKNOWN"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("UNKNOWN");

    assertThatThrownBy(() -> CollabMode.fromCode(" ")).isInstanceOf(IllegalArgumentException.class);
  }
}

package com.cimi.teams.guard.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** {@link GuardEvaluationRules} 纯领域防护规则单元测试（R25 / R27 / AG-044 / BG-007）。 */
class GuardEvaluationRulesTest {

  @Test
  void taskFenceRejectsChainedWakeupWhenTaskPausedOrCancelled() {
    GuardCheckResult blocked = GuardEvaluationRules.evaluateTaskFence(true, 1);
    assertThat(blocked.allowed()).isFalse();
    assertThat(blocked.violationType()).isEqualTo(GuardViolationType.TASK_PAUSED_OR_CANCELLED);
    assertThat(blocked.reason()).contains("暂停或已取消");

    GuardCheckResult humanDepthZero = GuardEvaluationRules.evaluateTaskFence(true, 0);
    assertThat(humanDepthZero.allowed()).isTrue();

    GuardCheckResult activeTask = GuardEvaluationRules.evaluateTaskFence(false, 3);
    assertThat(activeTask.allowed()).isTrue();
  }

  @Test
  void chainDepthBoundaryAllowsAtThresholdAndBlocksAbove() {
    assertThat(GuardEvaluationRules.evaluateChainDepth(6, 6).allowed()).isTrue();

    GuardCheckResult blocked = GuardEvaluationRules.evaluateChainDepth(7, 6);
    assertThat(blocked.allowed()).isFalse();
    assertThat(blocked.violationType()).isEqualTo(GuardViolationType.CHAIN_DEPTH_EXCEEDED);
    assertThat(blocked.violationType().requiresHumanContinueTodo()).isTrue();

    assertThatThrownBy(() -> GuardEvaluationRules.evaluateChainDepth(-1, 6))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void pingPongBoundaryAllowsAtThresholdAndBlocksAbove() {
    assertThat(GuardEvaluationRules.evaluatePingPong(4, 4).allowed()).isTrue();

    GuardCheckResult blocked = GuardEvaluationRules.evaluatePingPong(5, 4);
    assertThat(blocked.allowed()).isFalse();
    assertThat(blocked.violationType()).isEqualTo(GuardViolationType.PING_PONG_EXCEEDED);
    assertThat(blocked.violationType().requiresHumanContinueTodo()).isTrue();
  }

  @Test
  void concurrencyLimitBlocksWhenActiveReachesOrExceedsMax() {
    assertThat(GuardEvaluationRules.evaluateConcurrency(3, 4).allowed()).isTrue();

    GuardCheckResult atLimit = GuardEvaluationRules.evaluateConcurrency(4, 4);
    assertThat(atLimit.allowed()).isFalse();
    assertThat(atLimit.violationType()).isEqualTo(GuardViolationType.CONCURRENCY_LIMIT_EXCEEDED);
    assertThat(atLimit.violationType().requiresHumanContinueTodo()).isFalse();
  }

  @Test
  void canonicalMemberPairKeyIsOrderIndependent() {
    assertThat(GuardEvaluationRules.canonicalMemberPairKey("m-b", "m-a"))
        .isEqualTo("m-a:m-b")
        .isEqualTo(GuardEvaluationRules.canonicalMemberPairKey("m-a", "m-b"));
  }

  @Test
  void clampLimitEnforcesBounds() {
    assertThat(GuardEvaluationRules.clampLimit(0)).isEqualTo(GuardEvaluationRules.DEFAULT_LIMIT);
    assertThat(GuardEvaluationRules.clampLimit(-5)).isEqualTo(GuardEvaluationRules.DEFAULT_LIMIT);
    assertThat(GuardEvaluationRules.clampLimit(500)).isEqualTo(GuardEvaluationRules.MAX_LIMIT);
    assertThat(GuardEvaluationRules.clampLimit(20)).isEqualTo(20);
  }
}

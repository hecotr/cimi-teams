package com.cimi.teams.budget.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.budget.application.TokenBudgets.ExecutionLimits;
import com.cimi.teams.budget.application.TokenBudgets.Limit;
import com.cimi.teams.platform.core.error.BizException;
import org.junit.jupiter.api.Test;

class ExecutionLimitsTest {
  @Test
  void eachSettledLimitBlocksAtEqualityEvenWithoutModelTokens() {
    var limits = new ExecutionLimits(3L, 1200L);
    assertThat(new Limit("id", 5, 1, null, 4, limits, 2, 1199).exhausted()).isFalse();
    assertThat(new Limit("id", 5, 1, null, 5, limits, 2, 1199).exhausted()).isTrue();
    assertThat(new Limit("id", 5, 1, null, 0, limits, 3, 1199).exhausted()).isTrue();
    assertThat(new Limit("id", 5, 1, null, 0, limits, 2, 1200).exhausted()).isTrue();
  }

  @Test
  void noExecutionCapsIsDifferentFromInvalidCaps() {
    var uncapped = new ExecutionLimits(null, null);
    uncapped.validate();
    assertThat(uncapped.exceeded(Long.MAX_VALUE, Long.MAX_VALUE)).isFalse();
    assertThatThrownBy(() -> new ExecutionLimits(0L, null).validate())
        .isInstanceOf(BizException.class);
    assertThatThrownBy(() -> new ExecutionLimits(null, -1L).validate())
        .isInstanceOf(BizException.class);
  }
}

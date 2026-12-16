package com.cimi.teams.ops.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.error.BizException;
import org.junit.jupiter.api.Test;

/** {@link DeadLetterPolicy} 与 {@link DeadLetterStatus} 单元测试。 */
class DeadLetterPolicyTest {

  @Test
  void parseAndResolutionStatusRulesWork() {
    assertThat(DeadLetterStatus.parse("new")).isEqualTo(DeadLetterStatus.NEW);
    assertThat(DeadLetterStatus.parseResolution(null)).isEqualTo(DeadLetterStatus.RESOLVED);
    assertThat(DeadLetterStatus.parseResolution("replayed")).isEqualTo(DeadLetterStatus.REPLAYED);
    assertThat(DeadLetterStatus.parseResolution("ignored")).isEqualTo(DeadLetterStatus.IGNORED);

    assertThatThrownBy(() -> DeadLetterStatus.parseResolution("NEW"))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(() -> DeadLetterStatus.parse("UNKNOWN")).isInstanceOf(BizException.class);
  }

  @Test
  void coordinatesAndHealthEvaluationWork() {
    DeadLetterPolicy.validateCoordinates(0, 100L);
    assertThatThrownBy(() -> DeadLetterPolicy.validateCoordinates(-1, 0L))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(() -> DeadLetterPolicy.validateCoordinates(0, -1L))
        .isInstanceOf(BizException.class);

    assertThat(DeadLetterPolicy.evaluateHealthStatus(0L))
        .isEqualTo(DeadLetterPolicy.HEALTH_STATUS_HEALTHY);
    assertThat(DeadLetterPolicy.evaluateHealthStatus(2L))
        .isEqualTo(DeadLetterPolicy.HEALTH_STATUS_DEGRADED);
  }
}

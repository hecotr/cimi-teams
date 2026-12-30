package com.cimi.teams.budget.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.budget.api.UsageSummaryDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.List;
import org.junit.jupiter.api.Test;

/** {@link BudgetPolicy} 与 {@link UsageKind} 领域规则单元测试（含 R7 校验与汇总）。 */
class BudgetPolicyTest {

  @Test
  void parseUsageKindIgnoresCase() {
    assertThat(UsageKind.parse("turn")).isEqualTo(UsageKind.TURN);
    assertThat(UsageKind.parse(" SUMMARY ")).isEqualTo(UsageKind.SUMMARY);
    assertThatThrownBy(() -> UsageKind.parse("OTHER"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }

  @Test
  void validateDurationsEnforcesNonNegativeAndR7ActiveExecBound() {
    BudgetPolicy.validateDurations(5000L, 3200L);
    BudgetPolicy.validateDurations(null, 1000L);
    BudgetPolicy.validateDurations(2000L, null);

    assertThatThrownBy(() -> BudgetPolicy.validateDurations(-1L, 0L))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
    assertThatThrownBy(() -> BudgetPolicy.validateDurations(1000L, -5L))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
    assertThatThrownBy(() -> BudgetPolicy.validateDurations(1000L, 1200L))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }

  @Test
  void aggregateComputesTokensTurnsSummariesAndActiveExecMs() {
    List<UsageSnapshot> snapshots =
        List.of(
            new UsageSnapshot(UsageKind.TURN, 1200L, 400L, 5000L, 2100L),
            new UsageSnapshot(UsageKind.TURN, 800L, 200L, 3000L, 1900L),
            new UsageSnapshot(UsageKind.SUMMARY, 500L, 150L, 1200L, 1200L));

    UsageSummaryDto summary = BudgetPolicy.aggregate(BudgetPolicy.SCOPE_TEAM, "team-1", snapshots);

    assertThat(summary.scopeType()).isEqualTo("TEAM");
    assertThat(summary.scopeId()).isEqualTo("team-1");
    assertThat(summary.recordCount()).isEqualTo(3L);
    assertThat(summary.turnCount()).isEqualTo(2L);
    assertThat(summary.summaryCount()).isEqualTo(1L);
    assertThat(summary.totalInputTokens()).isEqualTo(2500L);
    assertThat(summary.totalOutputTokens()).isEqualTo(750L);
    assertThat(summary.totalTokens()).isEqualTo(3250L);
    assertThat(summary.totalDurationMs()).isEqualTo(9200L);
    assertThat(summary.totalActiveExecMs()).isEqualTo(5200L);
  }
}

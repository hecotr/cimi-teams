package com.cimi.teams.budget.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cimi.teams.budget.api.RecordUsageCommand;
import com.cimi.teams.budget.api.UsageLedgerDto;
import com.cimi.teams.budget.api.UsageSummaryDto;
import com.cimi.teams.budget.infrastructure.UsageLedgerEntity;
import com.cimi.teams.budget.infrastructure.UsageLedgerMapper;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** {@link BudgetApplicationService} 单元测试。 */
class BudgetApplicationServiceTest {

  private UsageLedgerMapper usageLedgerMapper;
  private BudgetApplicationService service;

  @BeforeEach
  void setUp() {
    usageLedgerMapper = mock(UsageLedgerMapper.class);
    service = new BudgetApplicationService(usageLedgerMapper, mock(TokenBudgets.class));
  }

  @Test
  void recordUsagePersistsActiveExecMsAndFallbacksRootTaskId() {
    when(usageLedgerMapper.insert(any(UsageLedgerEntity.class))).thenReturn(1);

    RecordUsageCommand command =
        new RecordUsageCommand(
            "team-1",
            "sess-1",
            "task-1",
            null,
            "member-1",
            "act-1",
            "turn",
            "claude-3-7-sonnet",
            1500L,
            600L,
            0L,
            8000L,
            2400L);

    UsageLedgerDto dto = service.recordUsage(command);

    assertThat(dto.id()).isNotBlank();
    assertThat(dto.kind()).isEqualTo("TURN");
    assertThat(dto.rootTaskId()).isEqualTo("task-1");
    assertThat(dto.totalTokens()).isEqualTo(2100L);
    assertThat(dto.durationMs()).isEqualTo(8000L);
    assertThat(dto.activeExecMs()).isEqualTo(2400L);

    ArgumentCaptor<UsageLedgerEntity> captor = ArgumentCaptor.forClass(UsageLedgerEntity.class);
    verify(usageLedgerMapper).insert(captor.capture());
    assertThat(captor.getValue().getActivationId()).isEqualTo("act-1");
    assertThat(captor.getValue().getActiveExecMs()).isEqualTo(2400L);
  }

  @Test
  void summarizeTeamAndTaskUsageAggregatesRows() {
    UsageLedgerEntity row1 = new UsageLedgerEntity();
    row1.setTeamId("team-1");
    row1.setRootTaskId("root-1");
    row1.setKind("TURN");
    row1.setInputTokens(1000L);
    row1.setOutputTokens(500L);
    row1.setDurationMs(4000L);
    row1.setActiveExecMs(1500L);

    UsageLedgerEntity row2 = new UsageLedgerEntity();
    row2.setTeamId("team-1");
    row2.setRootTaskId("root-1");
    row2.setKind("SUMMARY");
    row2.setInputTokens(300L);
    row2.setOutputTokens(100L);
    row2.setDurationMs(900L);
    row2.setActiveExecMs(900L);

    when(usageLedgerMapper.selectList(any())).thenReturn(List.of(row1, row2));

    UsageSummaryDto teamSummary = service.summarizeTeamUsage("team-1");
    assertThat(teamSummary.scopeType()).isEqualTo("TEAM");
    assertThat(teamSummary.totalTokens()).isEqualTo(1900L);
    assertThat(teamSummary.totalActiveExecMs()).isEqualTo(2400L);

    UsageSummaryDto taskSummary = service.summarizeTaskUsage("root-1");
    assertThat(taskSummary.scopeType()).isEqualTo("TASK");
    assertThat(taskSummary.turnCount()).isEqualTo(1L);
    assertThat(taskSummary.summaryCount()).isEqualTo(1L);
  }

  @Test
  void recordUsageRejectsNullOrNegativeTokens() {
    assertThatThrownBy(() -> service.recordUsage(null))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);

    RecordUsageCommand badTokens =
        new RecordUsageCommand(
            "team-1", null, null, null, null, null, "TURN", "gpt-4o", -10L, 0L, 0L, 100L, 50L);
    assertThatThrownBy(() -> service.recordUsage(badTokens))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }
}

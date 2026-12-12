package com.cimi.teams.query.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.cimi.teams.query.api.TaskBoardItemDto;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** {@link WorkbenchAggregationPolicy} 单元测试。 */
class WorkbenchAggregationPolicyTest {

  @Test
  void mergeDistinctIdsPreservesOrderAndDropsBlanks() {
    List<String> merged =
        WorkbenchAggregationPolicy.mergeDistinctIds(
            List.of("t-1", " ", "t-2"), List.of("t-2", "t-3"));
    assertThat(merged).containsExactly("t-1", "t-2", "t-3");
  }

  @Test
  void groupAndCountTasksByStatusWorks() {
    LocalDateTime now = LocalDateTime.of(2026, 12, 12, 12, 0);
    TaskBoardItemDto a =
        new TaskBoardItemDto("1", "A", "IN_PROGRESS", "HIGH", "m-1", false, null, null, now);
    TaskBoardItemDto b =
        new TaskBoardItemDto("2", "B", "IN_PROGRESS", "MEDIUM", "m-2", false, null, null, now);
    TaskBoardItemDto c =
        new TaskBoardItemDto("3", "C", "DONE", "LOW", "m-1", false, null, null, now);

    Map<String, List<TaskBoardItemDto>> board =
        WorkbenchAggregationPolicy.groupTasksByStatus(List.of(a, b, c));
    Map<String, Long> counts = WorkbenchAggregationPolicy.countTasksByStatus(board);

    assertThat(board.get("IN_PROGRESS")).hasSize(2);
    assertThat(board.get("DONE")).hasSize(1);
    assertThat(counts).containsEntry("IN_PROGRESS", 2L).containsEntry("DONE", 1L);
    assertThat(WorkbenchAggregationPolicy.isActiveTaskStatus("IN_PROGRESS")).isTrue();
    assertThat(WorkbenchAggregationPolicy.isActiveTaskStatus("DONE")).isFalse();
  }
}

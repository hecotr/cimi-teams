package com.cimi.teams.task.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** {@link TaskDependencyDagValidator} 领域环检测与下游解锁测试。 */
class TaskDependencyDagValidatorTest {

  @Test
  void shouldRejectSelfLoopDependency() {
    assertThatThrownBy(
            () -> TaskDependencyDagValidator.validateNoCycle(List.of(), "task-1", "task-1"))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex -> {
              BizException biz = (BizException) ex;
              assertThat(biz.getErrorCode()).isEqualTo(TeamsErrorCode.TASK_4221);
              assertThat(biz.getDetails()).containsKey("cycle");
            });
  }

  @Test
  void shouldRejectDirectTwoNodeCycle() {
    List<TaskDependencyDagValidator.DependencyEdge> existing =
        List.of(new TaskDependencyDagValidator.DependencyEdge("A", "B"));

    assertThatThrownBy(() -> TaskDependencyDagValidator.validateNoCycle(existing, "B", "A"))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex -> {
              BizException biz = (BizException) ex;
              assertThat(biz.getErrorCode()).isEqualTo(TeamsErrorCode.TASK_4221);
              assertThat(biz.getDetails().get("cycle")).isEqualTo(List.of("B", "A", "B"));
            });
  }

  @Test
  void shouldRejectMultiHopTransitiveCycle() {
    List<TaskDependencyDagValidator.DependencyEdge> existing =
        List.of(
            new TaskDependencyDagValidator.DependencyEdge("A", "B"),
            new TaskDependencyDagValidator.DependencyEdge("B", "C"),
            new TaskDependencyDagValidator.DependencyEdge("C", "D"));

    assertThatThrownBy(() -> TaskDependencyDagValidator.validateNoCycle(existing, "D", "A"))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex -> {
              BizException biz = (BizException) ex;
              assertThat(biz.getErrorCode()).isEqualTo(TeamsErrorCode.TASK_4221);
              assertThat(biz.getDetails().get("cycle")).isEqualTo(List.of("D", "A", "B", "C", "D"));
            });
  }

  @Test
  void shouldAllowDiamondDagWithoutCycle() {
    List<TaskDependencyDagValidator.DependencyEdge> existing =
        List.of(
            new TaskDependencyDagValidator.DependencyEdge("A", "B"),
            new TaskDependencyDagValidator.DependencyEdge("A", "C"),
            new TaskDependencyDagValidator.DependencyEdge("B", "D"));

    assertThatCode(() -> TaskDependencyDagValidator.validateNoCycle(existing, "C", "D"))
        .doesNotThrowAnyException();
  }

  @Test
  void shouldFindUnlockableBlockedDownstreamsOnlyWhenAllUpstreamsCompleted() {
    List<TaskDependencyDagValidator.DependencyEdge> edges =
        List.of(
            new TaskDependencyDagValidator.DependencyEdge("A", "C"),
            new TaskDependencyDagValidator.DependencyEdge("B", "C"),
            new TaskDependencyDagValidator.DependencyEdge("A", "D"),
            new TaskDependencyDagValidator.DependencyEdge("A", "E"));

    Map<String, TaskStatus> statuses =
        Map.of(
            "A", TaskStatus.COMPLETED,
            "B", TaskStatus.IN_PROGRESS,
            "C", TaskStatus.BLOCKED,
            "D", TaskStatus.BLOCKED,
            "E", TaskStatus.READY);

    List<String> unlockable =
        TaskDependencyDagValidator.findUnlockableDownstreams("A", edges, statuses);

    assertThat(unlockable).containsExactly("D");
  }
}

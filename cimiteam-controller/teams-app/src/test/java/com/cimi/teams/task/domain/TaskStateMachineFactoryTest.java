package com.cimi.teams.task.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import com.cimi.teams.platform.statemachine.StateMachine;
import com.cimi.teams.platform.statemachine.TransitionResult;
import org.junit.jupiter.api.Test;

/** {@link TaskStateMachineFactory} 任务状态机转换规则测试。 */
class TaskStateMachineFactoryTest {

  private final StateMachine<TaskStatus, TaskCommand, TaskTransitionContext> stateMachine =
      TaskStateMachineFactory.defaultInstance();

  @Test
  void retriesOnlyFailedWorkWithCompletedDependencies() {
    var ready = TaskTransitionContext.of(true);
    var failed = stateMachine.fire(TaskStatus.IN_PROGRESS, TaskCommand.FAIL, ready).toState();
    assertThat(failed).isEqualTo(TaskStatus.FAILED);
    assertThat(failed.isTerminal()).isFalse();
    assertThat(failed.isPausedOrCancelled()).isTrue();
    assertThat(stateMachine.allowedCommands(failed))
        .containsExactlyInAnyOrder(TaskCommand.RETRY, TaskCommand.CANCEL);
    assertThat(stateMachine.canFire(failed, TaskCommand.RETRY, TaskTransitionContext.of(false)))
        .isFalse();
    assertThat(stateMachine.fire(failed, TaskCommand.RETRY, ready).toState())
        .isEqualTo(TaskStatus.IN_PROGRESS);
    assertThat(stateMachine.fire(failed, TaskCommand.CANCEL, ready).toState())
        .isEqualTo(TaskStatus.CANCELLED);
    for (var status : TaskStatus.values()) {
      if (status != failed)
        assertThat(stateMachine.canFire(status, TaskCommand.RETRY, ready)).isFalse();
    }
  }

  @Test
  void shouldExecuteHappyPathLifecycleTransitions() {
    TaskTransitionContext readyCtx = TaskTransitionContext.of(true);

    TransitionResult<TaskStatus, TaskCommand> r1 =
        stateMachine.fire(TaskStatus.BACKLOG, TaskCommand.MARK_READY, readyCtx);
    assertThat(r1.toState()).isEqualTo(TaskStatus.READY);

    TransitionResult<TaskStatus, TaskCommand> r2 =
        stateMachine.fire(TaskStatus.READY, TaskCommand.START, readyCtx);
    assertThat(r2.toState()).isEqualTo(TaskStatus.IN_PROGRESS);

    TransitionResult<TaskStatus, TaskCommand> r3 =
        stateMachine.fire(TaskStatus.IN_PROGRESS, TaskCommand.SUBMIT, readyCtx);
    assertThat(r3.toState()).isEqualTo(TaskStatus.IN_REVIEW);

    TransitionResult<TaskStatus, TaskCommand> r4 =
        stateMachine.fire(TaskStatus.IN_REVIEW, TaskCommand.COMPLETE, readyCtx);
    assertThat(r4.toState()).isEqualTo(TaskStatus.COMPLETED);

    TransitionResult<TaskStatus, TaskCommand> r5 =
        stateMachine.fire(TaskStatus.COMPLETED, TaskCommand.ARCHIVE, readyCtx);
    assertThat(r5.toState()).isEqualTo(TaskStatus.ARCHIVED);
  }

  @Test
  void shouldSupportBlockUnblockPauseResumeAndCancel() {
    TaskTransitionContext ctx = TaskTransitionContext.of(true);

    assertThat(stateMachine.fire(TaskStatus.IN_PROGRESS, TaskCommand.BLOCK, ctx).toState())
        .isEqualTo(TaskStatus.BLOCKED);
    assertThat(stateMachine.fire(TaskStatus.BLOCKED, TaskCommand.UNBLOCK, ctx).toState())
        .isEqualTo(TaskStatus.READY);
    assertThat(stateMachine.fire(TaskStatus.READY, TaskCommand.PAUSE, ctx).toState())
        .isEqualTo(TaskStatus.PAUSED);
    assertThat(stateMachine.fire(TaskStatus.PAUSED, TaskCommand.RESUME, ctx).toState())
        .isEqualTo(TaskStatus.READY);
    assertThat(stateMachine.fire(TaskStatus.IN_PROGRESS, TaskCommand.CANCEL, ctx).toState())
        .isEqualTo(TaskStatus.CANCELLED);
    assertThat(stateMachine.fire(TaskStatus.CANCELLED, TaskCommand.ARCHIVE, ctx).toState())
        .isEqualTo(TaskStatus.ARCHIVED);
  }

  @Test
  void shouldRejectStartWhenUpstreamIncomplete() {
    TaskTransitionContext blockedCtx = TaskTransitionContext.of(false);

    assertThat(stateMachine.canFire(TaskStatus.READY, TaskCommand.START, blockedCtx)).isFalse();
    assertThatThrownBy(() -> stateMachine.fire(TaskStatus.READY, TaskCommand.START, blockedCtx))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex -> {
              BizException biz = (BizException) ex;
              assertThat(biz.getErrorCode()).isEqualTo(TeamsErrorCode.TASK_4220);
            });
  }

  @Test
  void shouldRejectTransitionsFromArchivedTerminalState() {
    TaskTransitionContext ctx = TaskTransitionContext.of(true);

    assertThat(stateMachine.allowedCommands(TaskStatus.ARCHIVED)).isEmpty();
    assertThatThrownBy(() -> stateMachine.fire(TaskStatus.ARCHIVED, TaskCommand.START, ctx))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode()).isEqualTo(TeamsErrorCode.TASK_4220));
  }
}

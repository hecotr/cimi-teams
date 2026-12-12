package com.cimi.teams.platform.statemachine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** {@link StateMachine} 与 {@link StateMachineBuilder} 单元测试。 */
class StateMachineTest {

  enum TaskState {
    PENDING,
    RUNNING,
    COMPLETED,
    CANCELLED
  }

  enum TaskCommand {
    START,
    COMPLETE,
    CANCEL
  }

  static final class TaskCtx {
    private final boolean assigneePresent;
    private final AtomicInteger actionCount = new AtomicInteger();

    TaskCtx(boolean assigneePresent) {
      this.assigneePresent = assigneePresent;
    }

    boolean isAssigneePresent() {
      return assigneePresent;
    }

    void recordAction() {
      actionCount.incrementAndGet();
    }

    int actionCount() {
      return actionCount.get();
    }
  }

  private StateMachine<TaskState, TaskCommand, TaskCtx> buildTaskStateMachine() {
    return StateMachine.<TaskState, TaskCommand, TaskCtx>builder()
        .transition()
        .from(TaskState.PENDING)
        .on(TaskCommand.START)
        .to(TaskState.RUNNING)
        .guard(TaskCtx::isAssigneePresent)
        .action(TaskCtx::recordAction)
        .and()
        .transition()
        .from(TaskState.PENDING)
        .on(TaskCommand.CANCEL)
        .to(TaskState.CANCELLED)
        .and()
        .transition()
        .from(TaskState.RUNNING)
        .on(TaskCommand.COMPLETE)
        .to(TaskState.COMPLETED)
        .action(TaskCtx::recordAction)
        .and()
        .build();
  }

  @Test
  void fireShouldTransitionExecuteActionAndReturnResult() {
    StateMachine<TaskState, TaskCommand, TaskCtx> sm = buildTaskStateMachine();
    TaskCtx ctx = new TaskCtx(true);

    TransitionResult<TaskState, TaskCommand> result =
        sm.fire(TaskState.PENDING, TaskCommand.START, ctx);

    assertThat(result.fromState()).isEqualTo(TaskState.PENDING);
    assertThat(result.toState()).isEqualTo(TaskState.RUNNING);
    assertThat(result.command()).isEqualTo(TaskCommand.START);
    assertThat(result.occurredAt()).isNotNull();
    assertThat(ctx.actionCount()).isEqualTo(1);
  }

  @Test
  void fireShouldThrowBizExceptionWhenGuardRejectsWithoutRunningAction() {
    StateMachine<TaskState, TaskCommand, TaskCtx> sm = buildTaskStateMachine();
    TaskCtx ctx = new TaskCtx(false);

    assertThat(sm.canFire(TaskState.PENDING, TaskCommand.START, ctx)).isFalse();
    assertThatThrownBy(() -> sm.fire(TaskState.PENDING, TaskCommand.START, ctx))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex -> {
              BizException biz = (BizException) ex;
              assertThat(biz.getErrorCode()).isEqualTo(CommonErrorCode.COMMON_4221);
              assertThat(biz.getDetails())
                  .containsEntry("currentState", TaskState.PENDING.name())
                  .containsEntry("command", TaskCommand.START.name());
            });
    assertThat(ctx.actionCount()).isZero();
  }

  @Test
  void fireShouldThrowBizExceptionOnIllegalTransitionWithCustomErrorCode() {
    StateMachine<TaskState, TaskCommand, TaskCtx> sm =
        StateMachine.<TaskState, TaskCommand, TaskCtx>builder()
            .invalidTransitionErrorCode(TeamsErrorCode.TASK_4220)
            .addTransition(TaskState.PENDING, TaskCommand.START, TaskState.RUNNING)
            .build();

    assertThatThrownBy(() -> sm.fire(TaskState.COMPLETED, TaskCommand.START, new TaskCtx(true)))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex -> {
              BizException biz = (BizException) ex;
              assertThat(biz.getErrorCode()).isEqualTo(TeamsErrorCode.TASK_4220);
              assertThat(biz.getDetails())
                  .containsEntry("currentState", TaskState.COMPLETED.name());
            });
  }

  @Test
  void canFireAndAllowedCommandsShouldReflectConfiguredRules() {
    StateMachine<TaskState, TaskCommand, TaskCtx> sm = buildTaskStateMachine();

    assertThat(sm.canFire(TaskState.PENDING, TaskCommand.START, new TaskCtx(true))).isTrue();
    assertThat(sm.canFire(TaskState.PENDING, TaskCommand.COMPLETE, new TaskCtx(true))).isFalse();

    Set<TaskCommand> pendingAllowed = sm.allowedCommands(TaskState.PENDING);
    assertThat(pendingAllowed).containsExactlyInAnyOrder(TaskCommand.START, TaskCommand.CANCEL);
    assertThatThrownBy(() -> pendingAllowed.add(TaskCommand.COMPLETE))
        .isInstanceOf(UnsupportedOperationException.class);

    assertThat(sm.allowedCommands(TaskState.COMPLETED)).isEmpty();
  }

  @Test
  void builderShouldRejectDuplicateTransition() {
    StateMachineBuilder<TaskState, TaskCommand, TaskCtx> builder =
        StateMachine.<TaskState, TaskCommand, TaskCtx>builder()
            .addTransition(TaskState.PENDING, TaskCommand.START, TaskState.RUNNING);

    assertThatThrownBy(
            () -> builder.addTransition(TaskState.PENDING, TaskCommand.START, TaskState.CANCELLED))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void stateMachineShouldBeThreadSafeUnderConcurrentFire() throws Exception {
    StateMachine<TaskState, TaskCommand, TaskCtx> sm = buildTaskStateMachine();
    int workers = 4;
    int totalTasks = 40;
    ThreadPoolExecutor pool =
        new ThreadPoolExecutor(
            workers, workers, 0L, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(totalTasks));
    try {
      List<Callable<TransitionResult<TaskState, TaskCommand>>> callables = new ArrayList<>();
      for (int i = 0; i < totalTasks; i++) {
        callables.add(() -> sm.fire(TaskState.PENDING, TaskCommand.START, new TaskCtx(true)));
      }
      List<Future<TransitionResult<TaskState, TaskCommand>>> futures = pool.invokeAll(callables);
      for (Future<TransitionResult<TaskState, TaskCommand>> future : futures) {
        TransitionResult<TaskState, TaskCommand> result = future.get(5, TimeUnit.SECONDS);
        assertThat(result.toState()).isEqualTo(TaskState.RUNNING);
      }
    } finally {
      pool.shutdownNow();
    }
  }
}

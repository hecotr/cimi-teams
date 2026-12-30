package com.cimi.teams.task.domain;

import com.cimi.teams.platform.core.error.TeamsErrorCode;
import com.cimi.teams.platform.statemachine.StateMachine;
import com.cimi.teams.platform.statemachine.StateMachineBuilder;

/**
 * 任务状态机工厂（复用 {@code platform-statemachine}）。
 *
 * <p>构建不可变且线程安全的任务状态机单例，非法转换或守卫未通过统一抛出 {@link TeamsErrorCode#TASK_4220}。
 */
public final class TaskStateMachineFactory {

  private static final StateMachine<TaskStatus, TaskCommand, TaskTransitionContext>
      DEFAULT_INSTANCE = create();

  private TaskStateMachineFactory() {}

  /**
   * 获取线程安全的默认任务状态机单例。
   *
   * @return 任务状态机实例
   */
  public static StateMachine<TaskStatus, TaskCommand, TaskTransitionContext> defaultInstance() {
    return DEFAULT_INSTANCE;
  }

  /**
   * 构建新的任务状态机实例。
   *
   * @return 任务状态机
   */
  public static StateMachine<TaskStatus, TaskCommand, TaskTransitionContext> create() {
    StateMachineBuilder<TaskStatus, TaskCommand, TaskTransitionContext> builder =
        StateMachine.<TaskStatus, TaskCommand, TaskTransitionContext>builder()
            .invalidTransitionErrorCode(TeamsErrorCode.TASK_4220);

    // BACKLOG 出边
    builder
        .addTransition(TaskStatus.BACKLOG, TaskCommand.MARK_READY, TaskStatus.READY)
        .transition()
        .from(TaskStatus.BACKLOG)
        .on(TaskCommand.START)
        .to(TaskStatus.IN_PROGRESS)
        .guard(ctx -> ctx == null || ctx.allUpstreamCompleted())
        .and()
        .addTransition(TaskStatus.BACKLOG, TaskCommand.BLOCK, TaskStatus.BLOCKED)
        .addTransition(TaskStatus.BACKLOG, TaskCommand.PAUSE, TaskStatus.PAUSED)
        .addTransition(TaskStatus.BACKLOG, TaskCommand.CANCEL, TaskStatus.CANCELLED);

    // READY 出边
    builder
        .transition()
        .from(TaskStatus.READY)
        .on(TaskCommand.START)
        .to(TaskStatus.IN_PROGRESS)
        .guard(ctx -> ctx == null || ctx.allUpstreamCompleted())
        .and()
        .addTransition(TaskStatus.READY, TaskCommand.BLOCK, TaskStatus.BLOCKED)
        .addTransition(TaskStatus.READY, TaskCommand.PAUSE, TaskStatus.PAUSED)
        .addTransition(TaskStatus.READY, TaskCommand.CANCEL, TaskStatus.CANCELLED);

    // IN_PROGRESS 出边
    builder
        .addTransition(TaskStatus.IN_PROGRESS, TaskCommand.SUBMIT, TaskStatus.IN_REVIEW)
        .addTransition(TaskStatus.IN_PROGRESS, TaskCommand.COMPLETE, TaskStatus.COMPLETED)
        .addTransition(TaskStatus.IN_PROGRESS, TaskCommand.BLOCK, TaskStatus.BLOCKED)
        .addTransition(TaskStatus.IN_PROGRESS, TaskCommand.FAIL, TaskStatus.FAILED)
        .addTransition(TaskStatus.IN_PROGRESS, TaskCommand.PAUSE, TaskStatus.PAUSED)
        .addTransition(TaskStatus.IN_PROGRESS, TaskCommand.CANCEL, TaskStatus.CANCELLED);

    // IN_REVIEW 出边
    builder
        .addTransition(TaskStatus.IN_REVIEW, TaskCommand.COMPLETE, TaskStatus.COMPLETED)
        .addTransition(TaskStatus.IN_REVIEW, TaskCommand.REWORK, TaskStatus.IN_PROGRESS)
        .addTransition(TaskStatus.IN_REVIEW, TaskCommand.BLOCK, TaskStatus.BLOCKED)
        .addTransition(TaskStatus.IN_REVIEW, TaskCommand.PAUSE, TaskStatus.PAUSED)
        .addTransition(TaskStatus.IN_REVIEW, TaskCommand.CANCEL, TaskStatus.CANCELLED);

    // BLOCKED 出边
    builder
        .addTransition(TaskStatus.BLOCKED, TaskCommand.UNBLOCK, TaskStatus.READY)
        .addTransition(TaskStatus.BLOCKED, TaskCommand.PAUSE, TaskStatus.PAUSED)
        .addTransition(TaskStatus.BLOCKED, TaskCommand.CANCEL, TaskStatus.CANCELLED);

    builder
        .transition()
        .from(TaskStatus.FAILED)
        .on(TaskCommand.RETRY)
        .to(TaskStatus.IN_PROGRESS)
        .guard(ctx -> ctx != null && ctx.allUpstreamCompleted())
        .and()
        .addTransition(TaskStatus.FAILED, TaskCommand.CANCEL, TaskStatus.CANCELLED);

    // PAUSED 出边
    builder
        .addTransition(TaskStatus.PAUSED, TaskCommand.RESUME, TaskStatus.READY)
        .addTransition(TaskStatus.PAUSED, TaskCommand.CANCEL, TaskStatus.CANCELLED);

    // 终态归档出边
    builder
        .addTransition(TaskStatus.COMPLETED, TaskCommand.ARCHIVE, TaskStatus.ARCHIVED)
        .addTransition(TaskStatus.CANCELLED, TaskCommand.ARCHIVE, TaskStatus.ARCHIVED);

    return builder.build();
  }
}

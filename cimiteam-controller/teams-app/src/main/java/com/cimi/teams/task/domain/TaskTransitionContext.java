package com.cimi.teams.task.domain;

/**
 * 任务状态机转换守卫上下文（纯值对象）。
 *
 * @param allUpstreamCompleted 是否全部前置依赖任务均已完成
 */
public record TaskTransitionContext(boolean allUpstreamCompleted) {

  /**
   * 创建转换上下文。
   *
   * @param allUpstreamCompleted 是否全部前置依赖已完成
   * @return 上下文实例
   */
  public static TaskTransitionContext of(boolean allUpstreamCompleted) {
    return new TaskTransitionContext(allUpstreamCompleted);
  }
}

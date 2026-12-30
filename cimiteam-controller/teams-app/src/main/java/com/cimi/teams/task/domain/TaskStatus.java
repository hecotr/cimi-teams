package com.cimi.teams.task.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;

/**
 * 任务生命周期状态枚举。
 *
 * <p>涵盖待规划（{@code BACKLOG}）、就绪（{@code READY}）、进行中（{@code IN_PROGRESS}）、待验收（{@code
 * IN_REVIEW}）、阻塞（{@code BLOCKED}）、执行失败（{@code FAILED}）、暂停（{@code PAUSED}）以及终态（{@code COMPLETED} /
 * {@code CANCELLED} / {@code ARCHIVED}）。
 */
public enum TaskStatus {

  /** 待规划（尚未就绪）。 */
  BACKLOG,

  /** 就绪（可认领或启动）。 */
  READY,

  /** 进行中。 */
  IN_PROGRESS,

  /** 待验收或审核中。 */
  IN_REVIEW,

  /** 已阻塞（等待前置依赖或外部条件）。 */
  BLOCKED,

  /** 执行失败，停止调度，等待人工核对结果后重试或取消。 */
  FAILED,

  /** 已暂停（停止新调度并拦截链式唤醒，R27）。 */
  PAUSED,

  /** 已完成（终态）。 */
  COMPLETED,

  /** 已取消（终态）。 */
  CANCELLED,

  /** 已归档（终态且只读）。 */
  ARCHIVED;

  /**
   * 判断当前状态是否为终态（已完成、已取消或已归档）。
   *
   * @return 终态返回 {@code true}
   */
  public boolean isTerminal() {
    return this == COMPLETED || this == CANCELLED || this == ARCHIVED;
  }

  /**
   * 判断当前状态是否允许并发认领（仅 {@code BACKLOG} 与 {@code READY}）。
   *
   * @return 允许认领返回 {@code true}
   */
  public boolean isClaimable() {
    return this == BACKLOG || this == READY;
  }

  /**
   * 判断当前状态是否为暂停或已取消（供 R27 围栏判断）。
   *
   * @return 暂停或取消返回 {@code true}
   */
  public boolean isPausedOrCancelled() {
    return this == PAUSED || this == FAILED || this == CANCELLED;
  }

  /**
   * 按名称解析任务状态，非法值抛出 {@link CommonErrorCode#COMMON_4000}。
   *
   * @param raw 状态名称
   * @return 枚举值
   */
  public static TaskStatus fromName(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "任务状态不能为空");
    }
    try {
      return TaskStatus.valueOf(raw.trim().toUpperCase());
    } catch (IllegalArgumentException ex) {
      throw new BizException(CommonErrorCode.COMMON_4000, "不支持的任务状态: " + raw);
    }
  }
}

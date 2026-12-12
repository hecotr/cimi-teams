package com.cimi.teams.task.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;

/** 任务优先级枚举（{@code URGENT} / {@code HIGH} / {@code MEDIUM} / {@code LOW}）。 */
public enum TaskPriority {

  /** 紧急。 */
  URGENT(4),

  /** 高优先级。 */
  HIGH(3),

  /** 中优先级（默认）。 */
  MEDIUM(2),

  /** 低优先级。 */
  LOW(1);

  private final int weight;

  TaskPriority(int weight) {
    this.weight = weight;
  }

  /**
   * 返回优先级排序权重（值越大越紧急）。
   *
   * @return 权重值
   */
  public int weight() {
    return weight;
  }

  /**
   * 按名称解析任务优先级；为空时默认返回 {@link #MEDIUM}。
   *
   * @param raw 优先级字符串
   * @return 优先级枚举
   */
  public static TaskPriority fromName(String raw) {
    if (raw == null || raw.isBlank()) {
      return MEDIUM;
    }
    try {
      return TaskPriority.valueOf(raw.trim().toUpperCase());
    } catch (IllegalArgumentException ex) {
      throw new BizException(CommonErrorCode.COMMON_4000, "不支持的任务优先级: " + raw);
    }
  }
}

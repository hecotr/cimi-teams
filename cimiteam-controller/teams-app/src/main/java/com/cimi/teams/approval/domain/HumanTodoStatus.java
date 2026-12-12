package com.cimi.teams.approval.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/**
 * 真人待办生命周期状态枚举（R29 / R30）。
 *
 * <p>严格对齐 {@code phase1-db-schema.md §12.1}，状态仅允许 {@code OPEN} / {@code DECIDED} / {@code EXPIRED}
 * / {@code VOIDED}。
 */
public enum HumanTodoStatus {

  /** 待处理。 */
  OPEN,

  /** 已做出唯一决定。 */
  DECIDED,

  /** 已逾期失效并触发升级。 */
  EXPIRED,

  /** 已作废（如关联 Activation 进入终态、来源任务取消或产物版本被新轮次取代）。 */
  VOIDED;

  /**
   * 判断当前状态是否为终态（终态后不可再次决定）。
   *
   * @return 终态返回 {@code true}
   */
  public boolean isTerminal() {
    return this != OPEN;
  }

  /**
   * 解析待办状态字符串（大小写不敏感）。
   *
   * @param raw 原始状态字符串
   * @return 解析后的待办状态枚举
   * @throws BizException 状态为空或不合法时抛出 {@code COMMON_4000}
   */
  public static HumanTodoStatus parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "待办状态不能为空");
    }
    String normalized = raw.trim().toUpperCase(Locale.ROOT);
    for (HumanTodoStatus status : values()) {
      if (status.name().equals(normalized)) {
        return status;
      }
    }
    throw new BizException(CommonErrorCode.COMMON_4000, "不支持的待办状态: " + raw);
  }
}

package com.cimi.teams.approval.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/** 真人待办决定取值枚举（{@code phase1-db-schema.md §12.1}，{@code phase1-api.md §9}）。 */
public enum TodoDecisionValue {

  /** 批准 / 验收通过。 */
  APPROVE,

  /** 拒绝 / 验收驳回。 */
  REJECT,

  /** 工具权限：仅本次允许。 */
  ALLOW_ONCE,

  /** 工具权限：本会话总是允许。 */
  ALLOW_ALWAYS,

  /** 工具权限：仅本次拒绝。 */
  REJECT_ONCE,

  /** 工具权限：本会话总是拒绝。 */
  REJECT_ALWAYS,

  /** 提问澄清：已答复。 */
  ANSWERED,

  /** Guard 防护拦截：继续执行。 */
  CONTINUE,

  /** Guard 防护拦截：停止执行。 */
  STOP;

  /**
   * 判断当前决定取值是否允许用于指定的待办类型。
   *
   * @param type 待办类型
   * @return 匹配返回 {@code true}
   */
  public boolean isAllowedFor(HumanTodoType type) {
    if (type == null) {
      return false;
    }
    return switch (type) {
      case GENERAL_APPROVAL, TASK_ACCEPTANCE -> this == APPROVE || this == REJECT;
      case PERMISSION_APPROVAL ->
          this == ALLOW_ONCE
              || this == ALLOW_ALWAYS
              || this == REJECT_ONCE
              || this == REJECT_ALWAYS;
      case CLARIFICATION -> this == ANSWERED;
      case GUARD_CONTINUE -> this == CONTINUE || this == STOP;
    };
  }

  /**
   * 判断该决定是否属于“本会话总是允许/拒绝”的记住规则语义。
   *
   * @return 需在成员会话内记住返回 {@code true}
   */
  public boolean isAlwaysRule() {
    return this == ALLOW_ALWAYS || this == REJECT_ALWAYS;
  }

  /**
   * 判断该决定是否强制要求填写意见或驳回原因。
   *
   * @return 强制要求填写意见返回 {@code true}
   */
  public boolean requiresComment() {
    return this == REJECT || this == ANSWERED;
  }

  /**
   * 解析决定取值字符串（大小写不敏感）。
   *
   * @param raw 原始决定取值
   * @return 解析后的决定枚举
   * @throws BizException 取值为空或不合法时抛出 {@code COMMON_4000}
   */
  public static TodoDecisionValue parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "决定取值不能为空");
    }
    String normalized = raw.trim().toUpperCase(Locale.ROOT);
    for (TodoDecisionValue value : values()) {
      if (value.name().equals(normalized)) {
        return value;
      }
    }
    throw new BizException(CommonErrorCode.COMMON_4000, "不支持的决定取值: " + raw);
  }
}

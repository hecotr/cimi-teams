package com.cimi.teams.agent.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/**
 * ACP 工具权限决策结果值枚举（{@code phase1-db-schema.md §5.5}）。
 *
 * <p>对应 ACP {@code session/request_permission} 可选项与 {@code agt_permission_decision.decision} 字段。
 */
public enum PermissionDecisionValue {

  /** 仅允许本次调用。 */
  ALLOW_ONCE,

  /** 当前会话内总是允许同类调用。 */
  ALLOW_ALWAYS,

  /** 仅拒绝本次调用。 */
  REJECT_ONCE,

  /** 当前会话内总是拒绝同类调用。 */
  REJECT_ALWAYS;

  /**
   * 判断该决策是否为允许类型。
   *
   * @return {@code ALLOW_ONCE} 或 {@code ALLOW_ALWAYS} 时返回 {@code true}
   */
  public boolean isAllow() {
    return this == ALLOW_ONCE || this == ALLOW_ALWAYS;
  }

  /**
   * 判断该决策是否为会话级持久记住类型。
   *
   * @return {@code ALLOW_ALWAYS} 或 {@code REJECT_ALWAYS} 时返回 {@code true}
   */
  public boolean isAlways() {
    return this == ALLOW_ALWAYS || this == REJECT_ALWAYS;
  }

  /**
   * 将决策值转换为写入 {@code agt_session_permission_rule} 的会话级规则值。
   *
   * @return 允许类返回 {@link #ALLOW_ALWAYS}，拒绝类返回 {@link #REJECT_ALWAYS}
   */
  public PermissionDecisionValue toSessionRuleDecision() {
    return isAllow() ? ALLOW_ALWAYS : REJECT_ALWAYS;
  }

  /**
   * 解析决策值字符串（忽略前后空白与大小写）。
   *
   * @param raw 原始决策值字符串
   * @return 对应的 {@link PermissionDecisionValue} 枚举值
   * @throws BizException 当决策值为空或非法时抛出 {@link CommonErrorCode#COMMON_4000}
   */
  public static PermissionDecisionValue parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "权限决策取值不能为空");
    }
    String normalized = raw.trim().toUpperCase(Locale.ROOT);
    for (PermissionDecisionValue value : values()) {
      if (value.name().equals(normalized)) {
        return value;
      }
    }
    throw new BizException(CommonErrorCode.COMMON_4000, "非法的权限决策取值: " + raw);
  }
}

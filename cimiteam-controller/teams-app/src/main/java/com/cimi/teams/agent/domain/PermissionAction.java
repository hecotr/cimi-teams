package com.cimi.teams.agent.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/**
 * 工具权限策略动作枚举（{@code phase1-db-schema.md §18.2}）。
 *
 * <p>用于 Agent {@code tool_policy} 的默认动作与单条规则动作。
 */
public enum PermissionAction {

  /** 直接允许调用。 */
  ALLOW,

  /** 需要检查会话规则或转人工审批。 */
  ASK,

  /** 直接拒绝调用。 */
  DENY;

  /**
   * 解析权限动作字符串（支持大小写，如 {@code allow} / {@code ask} / {@code deny}）。
   *
   * @param raw 原始动作字符串
   * @return 对应的 {@link PermissionAction} 枚举值
   * @throws BizException 当动作为空或非法时抛出 {@link CommonErrorCode#COMMON_4000}
   */
  public static PermissionAction parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "权限策略动作不能为空");
    }
    String normalized = raw.trim().toUpperCase(Locale.ROOT);
    for (PermissionAction value : values()) {
      if (value.name().equals(normalized)) {
        return value;
      }
    }
    throw new BizException(CommonErrorCode.COMMON_4000, "非法的权限策略动作: " + raw);
  }
}

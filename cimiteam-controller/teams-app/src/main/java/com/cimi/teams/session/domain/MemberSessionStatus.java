package com.cimi.teams.session.domain;

import java.util.Locale;

/**
 * 成员会话状态枚举。
 *
 * <p>对应 {@code sess_member_session.status}，表示单个 Agent 成员会话的运行状态。
 */
public enum MemberSessionStatus {

  /** 活跃运行中，允许签发与校验 MCP 凭证。 */
  ACTIVE,

  /** 已暂停，暂停期间拒绝 MCP 调用与唤醒。 */
  PAUSED,

  /** 已关闭（如成员移出或会话终结），凭证永久失效。 */
  CLOSED;

  /**
   * 判断当前成员会话状态是否允许受理 MCP 调用。
   *
   * @return 仅 {@link #ACTIVE} 返回 {@code true}
   */
  public boolean canAcceptMcpCall() {
    return this == ACTIVE;
  }

  /**
   * 根据状态编码解析枚举值（大小写不敏感）。
   *
   * @param code 状态编码
   * @return 对应的枚举值
   * @throws IllegalArgumentException 编码为空或非法时抛出
   */
  public static MemberSessionStatus fromCode(String code) {
    if (code == null || code.isBlank()) {
      throw new IllegalArgumentException("MemberSessionStatus code must not be blank");
    }
    String normalized = code.trim().toUpperCase(Locale.ROOT);
    for (MemberSessionStatus value : values()) {
      if (value.name().equals(normalized)) {
        return value;
      }
    }
    throw new IllegalArgumentException("Unknown MemberSessionStatus: " + code);
  }
}

package com.cimi.teams.session.domain;

import java.util.Locale;

/**
 * 团队协作会话状态枚举。
 *
 * <p>对应 {@code sess_team_session.status}，表示协作会话的生命周期状态。
 */
public enum TeamSessionStatus {

  /** 活跃运行中。 */
  ACTIVE,

  /** 已暂停。 */
  PAUSED,

  /** 已完成。 */
  COMPLETED,

  /** 已取消。 */
  CANCELLED,

  /** 已归档（只读）。 */
  ARCHIVED;

  /**
   * 判断当前协作会话是否处于可执行的活跃状态。
   *
   * @return 活跃返回 {@code true}
   */
  public boolean isActive() {
    return this == ACTIVE;
  }

  /**
   * 根据状态编码解析枚举值（大小写不敏感）。
   *
   * @param code 状态编码
   * @return 对应的枚举值
   * @throws IllegalArgumentException 编码为空或非法时抛出
   */
  public static TeamSessionStatus fromCode(String code) {
    if (code == null || code.isBlank()) {
      throw new IllegalArgumentException("TeamSessionStatus code must not be blank");
    }
    String normalized = code.trim().toUpperCase(Locale.ROOT);
    for (TeamSessionStatus value : values()) {
      if (value.name().equals(normalized)) {
        return value;
      }
    }
    throw new IllegalArgumentException("Unknown TeamSessionStatus: " + code);
  }
}

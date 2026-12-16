package com.cimi.teams.session.domain;

import java.util.Locale;

/**
 * 团队协作会话类型枚举。
 *
 * <p>对应 {@code sess_team_session.kind}：团队群组对应 {@link #DISCUSSION}，任务会话对应 {@link #TASK}。
 */
public enum TeamSessionKind {

  /** 团队群组讨论会话。 */
  DISCUSSION,

  /** 任务协作会话。 */
  TASK;

  /**
   * 根据类型编码解析枚举值（大小写不敏感）。
   *
   * @param code 类型编码
   * @return 对应的枚举值
   * @throws IllegalArgumentException 编码为空或非法时抛出
   */
  public static TeamSessionKind fromCode(String code) {
    if (code == null || code.isBlank()) {
      throw new IllegalArgumentException("TeamSessionKind code must not be blank");
    }
    String normalized = code.trim().toUpperCase(Locale.ROOT);
    for (TeamSessionKind value : values()) {
      if (value.name().equals(normalized)) {
        return value;
      }
    }
    throw new IllegalArgumentException("Unknown TeamSessionKind: " + code);
  }
}

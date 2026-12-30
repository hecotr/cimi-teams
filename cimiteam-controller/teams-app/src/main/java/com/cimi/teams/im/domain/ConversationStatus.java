package com.cimi.teams.im.domain;

import java.util.Locale;

/** 会话生命周期状态枚举（{@code im_conversation.status}）。 */
public enum ConversationStatus {
  /** 活跃可发言状态。 */
  ACTIVE,
  /** 已归档只读状态。 */
  ARCHIVED;

  /**
   * 解析会话状态字符串。
   *
   * @param raw 原始字符串
   * @return 枚举值
   */
  public static ConversationStatus parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new IllegalArgumentException("conversation status must not be blank");
    }
    return valueOf(raw.trim().toUpperCase(Locale.ROOT));
  }
}

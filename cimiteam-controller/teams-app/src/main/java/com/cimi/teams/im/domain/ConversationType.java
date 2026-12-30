package com.cimi.teams.im.domain;

import java.util.Locale;

/** 会话类型枚举（{@code im_conversation.type}）。 */
public enum ConversationType {
  /** 团队群组（含默认群组与主题群组）。 */
  TEAM_CHANNEL,
  /** 任务会话。 */
  TASK_THREAD;

  /**
   * 解析会话类型字符串。
   *
   * @param raw 原始字符串
   * @return 枚举值
   */
  public static ConversationType parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new IllegalArgumentException("conversation type must not be blank");
    }
    return valueOf(raw.trim().toUpperCase(Locale.ROOT));
  }
}

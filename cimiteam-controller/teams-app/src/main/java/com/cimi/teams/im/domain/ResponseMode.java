package com.cimi.teams.im.domain;

import java.util.Locale;

/** 会话级响应模式枚举（{@code im_conversation.response_mode}）。 */
public enum ResponseMode {
  /** 由团队 Leader 统筹响应（任务会话默认）。 */
  LEADER_MANAGED,
  /** 仅结构化 @ 提及才唤醒 Agent（团队群组默认）。 */
  MENTION_ONLY,
  /** 人工讨论静默模式，不主动唤醒 Agent。 */
  HUMAN_DISCUSSION;

  /**
   * 解析响应模式字符串。
   *
   * @param raw 原始字符串
   * @return 枚举值
   */
  public static ResponseMode parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new IllegalArgumentException("response mode must not be blank");
    }
    return valueOf(raw.trim().toUpperCase(Locale.ROOT));
  }
}

package com.cimi.teams.im.domain;

import java.util.Locale;

/** 新成员历史消息可见性策略（{@code im_conversation.history_visibility}）。 */
public enum HistoryVisibility {
  /** 可见全部历史消息。 */
  ALL,
  /** 仅可见加入会话之后（{@code seq >= joined_seq}）的消息。 */
  SINCE_JOIN;

  /**
   * 解析历史可见性字符串。
   *
   * @param raw 原始字符串
   * @return 枚举值
   */
  public static HistoryVisibility parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new IllegalArgumentException("history visibility must not be blank");
    }
    return valueOf(raw.trim().toUpperCase(Locale.ROOT));
  }
}

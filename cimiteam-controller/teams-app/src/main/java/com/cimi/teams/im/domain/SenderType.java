package com.cimi.teams.im.domain;

import java.util.Locale;

/** 消息发送者类型枚举（{@code im_message.sender_type}，R28）。 */
public enum SenderType {
  /** 真人成员。 */
  HUMAN,
  /** Agent 成员。 */
  AGENT,
  /** 系统自动生成。 */
  SYSTEM,
  /** 二期 Fast Path 助手预留，Router 对其固定走 {@code NONE}（R28）。 */
  ASSISTANT;

  /**
   * 解析发送者类型字符串。
   *
   * @param raw 原始字符串
   * @return 枚举值
   */
  public static SenderType parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new IllegalArgumentException("sender type must not be blank");
    }
    return valueOf(raw.trim().toUpperCase(Locale.ROOT));
  }
}

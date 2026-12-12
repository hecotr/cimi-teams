package com.cimi.teams.im.domain;

import java.util.Locale;

/** 消息类型枚举（{@code im_message.type}）。 */
public enum MessageType {
  /** 纯文本消息。 */
  TEXT,
  /** Markdown 富文本消息。 */
  MARKDOWN,
  /** 图片消息。 */
  IMAGE,
  /** 文件附件消息。 */
  FILE,
  /** 结构化业务卡片消息（任务卡、待办卡、审批卡等）。 */
  CARD,
  /** 系统事件消息（改名、成员进出、撤回墓碑等）。 */
  SYSTEM,
  /** Agent 正式输出消息。 */
  AGENT_OUTPUT;

  /**
   * 解析消息类型字符串。
   *
   * @param raw 原始字符串
   * @return 枚举值
   */
  public static MessageType parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new IllegalArgumentException("message type must not be blank");
    }
    return valueOf(raw.trim().toUpperCase(Locale.ROOT));
  }
}

package com.cimi.teams.im.domain;

import java.util.Locale;

/** 消息与任务关联类型枚举（{@code im_message_task_link.link_type}，R12）。 */
public enum MessageTaskLinkType {
  /** 由消息创建任务的源消息。 */
  SOURCE,
  /** 关联到已有任务的相关消息。 */
  RELATED,
  /** 生成任务卡片时同事务写入的卡片关联，便于任务状态变更反查卡片消息（R12）。 */
  CARD;

  /**
   * 解析关联类型。
   *
   * @param raw 原始字符串
   * @return 枚举值
   */
  public static MessageTaskLinkType parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new IllegalArgumentException("link type must not be blank");
    }
    return valueOf(raw.trim().toUpperCase(Locale.ROOT));
  }
}

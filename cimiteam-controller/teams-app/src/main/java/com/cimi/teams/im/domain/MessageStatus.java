package com.cimi.teams.im.domain;

/** 消息状态枚举（{@code im_message.status}）。 */
public enum MessageStatus {
  /** 正常可见消息。 */
  NORMAL,
  /** 已撤回消息（同事务追加 {@code MESSAGE_RECALLED} 墓碑消息，R4）。 */
  RECALLED
}

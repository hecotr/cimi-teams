package com.cimi.teams.im.domain;

import java.util.Locale;

/** 结构化 @ 提及目标类型枚举（{@code im_message_mention.target_type}）。 */
public enum MentionTargetType {
  /** 指定具体成员（真人或 Agent）。 */
  MEMBER,
  /** 团队当前 Leader（写入时解析为当时的 Leader 成员）。 */
  LEADER,
  /** 全体真人成员（不会唤醒 Agent，IM-021）。 */
  ALL_HUMANS;

  /**
   * 解析提及目标类型。
   *
   * @param raw 原始字符串
   * @return 枚举值
   */
  public static MentionTargetType parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new IllegalArgumentException("mention target type must not be blank");
    }
    return valueOf(raw.trim().toUpperCase(Locale.ROOT));
  }
}

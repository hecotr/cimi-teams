package com.cimi.teams.im.domain;

import java.util.Locale;

/** 确定性交互意图枚举（{@code im_message.interaction_mode}，R28）。 */
public enum InteractionMode {
  /** 普通消息，按正常路由流程处理。 */
  NORMAL,
  /** 仅群聊可用，Stage 0 禁唤 Agent（撤回墓碑消息也采用此模式，R4）。 */
  ASIDE,
  /** 快问路径预留，一期降级按 {@link #NORMAL} 处理（R28）。 */
  FAST_ASK;

  /**
   * 解析交互意图字符串，空白时默认返回 {@link #NORMAL}。
   *
   * @param raw 原始字符串
   * @return 枚举值
   */
  public static InteractionMode parseOrDefault(String raw) {
    if (raw == null || raw.isBlank()) {
      return NORMAL;
    }
    return valueOf(raw.trim().toUpperCase(Locale.ROOT));
  }
}

package com.cimi.teams.im.domain;

import java.util.Locale;

/** 消息触发因果来源枚举（{@code im_message.causation_type}，R28）。 */
public enum CausationType {
  /** 真人主动发起。 */
  USER,
  /** Agent 主动发起。 */
  AGENT,
  /** 系统事件触发。 */
  SYSTEM,
  /** 由某条消息触发。 */
  MESSAGE,
  /** 由某次 Activation 触发。 */
  ACTIVATION,
  /** 由任务流转触发。 */
  TASK,
  /** 由待办/审批触发。 */
  TODO,
  /** 自动化规则续办已有任务。 */
  ROUTINE,
  /** 快问路径预留（R28）。 */
  FAST_PATH;

  /**
   * 解析因果类型字符串，为空时返回 {@code null}。
   *
   * @param raw 原始字符串
   * @return 枚举值或 {@code null}
   */
  public static CausationType parseNullable(String raw) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    return valueOf(raw.trim().toUpperCase(Locale.ROOT));
  }
}

package com.cimi.teams.im.domain;

import java.util.Locale;

/** 流式草稿中止原因枚举（{@code STREAM_ABORT.reason}，R5/R6）。 */
public enum StreamAbortReason {
  /** 被人为或系统取消。 */
  CANCELLED,
  /** 执行失败。 */
  FAILED,
  /** Worker 宕机由对账任务中断落库。 */
  INTERRUPTED,
  /** Activation 主动让渡且无文本输出（R6）。 */
  YIELDED;

  /**
   * 解析中止原因。
   *
   * @param raw 原始字符串
   * @return 枚举值
   */
  public static StreamAbortReason parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new IllegalArgumentException("stream abort reason must not be blank");
    }
    return valueOf(raw.trim().toUpperCase(Locale.ROOT));
  }
}

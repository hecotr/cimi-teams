package com.cimi.teams.mailbox.domain;

import java.util.Locale;

/** 合作式让出类型枚举（对齐 {@code mb_activation.yield_kind} 与 {@code CompleteTurnRequest.yield_kind}）。 */
public enum YieldKind {

  /** 非让出（一期 OpenCode ACP 默认值）。 */
  NONE,

  /** 检查点让出，释放算力等待下轮续跑。 */
  YIELD_CHECKPOINT,

  /** 挂起让出。 */
  YIELD_SUSPEND,

  /** 等待外部事件让出（为二期 Harness 零算力等待预留）。 */
  YIELD_WAIT_EVENT;

  /**
   * 解析让出类型，空值或未知值默认回退至 {@link #NONE}。
   *
   * @param raw 原始字符串
   * @return 对应的 {@link YieldKind}
   */
  public static YieldKind parseOrDefault(String raw) {
    if (raw == null || raw.isBlank()) {
      return NONE;
    }
    String normalized = raw.trim().toUpperCase(Locale.ROOT);
    for (YieldKind kind : values()) {
      if (kind.name().equals(normalized)) {
        return kind;
      }
    }
    return NONE;
  }
}

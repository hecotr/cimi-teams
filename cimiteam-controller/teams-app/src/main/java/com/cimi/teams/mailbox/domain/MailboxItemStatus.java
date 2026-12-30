package com.cimi.teams.mailbox.domain;

import java.util.Locale;
import java.util.Optional;

/**
 * Agent 待办条目的生命周期状态枚举（对齐 {@code mb_mailbox_item.status}）。
 *
 * <p>包含待领取（{@link #READY}）、已领取执行中（{@link #CLAIMED}）、已完成（{@link #DONE}）、已跳过（{@link
 * #SKIPPED}）、已取消（{@link #CANCELLED}）与已失败（{@link #FAILED}）。
 */
public enum MailboxItemStatus {

  /** 就绪待领取，到达 {@code available_at} 后可被 Worker 领取。 */
  READY,

  /** 已被某个 Activation 领取并占用租约处理中。 */
  CLAIMED,

  /** 已被处理并确认完成。 */
  DONE,

  /** 已被确认跳过（如重复或不再适用）。 */
  SKIPPED,

  /** 已被取消（消息撤回、任务暂停/取消或 R27 级联取消）。 */
  CANCELLED,

  /** 不可重试失败或超过最大重试次数。 */
  FAILED;

  /**
   * 判断当前状态是否为终态。
   *
   * @return 若为 {@link #DONE}、{@link #SKIPPED}、{@link #CANCELLED} 或 {@link #FAILED} 返回 {@code true}
   */
  public boolean isTerminal() {
    return this == DONE || this == SKIPPED || this == CANCELLED || this == FAILED;
  }

  /**
   * 按名称解析待办状态（兼容 {@code LEASED} 别名映射到 {@link #CLAIMED}）。
   *
   * @param raw 原始状态字符串
   * @return 匹配的状态枚举，不合法时返回 {@link Optional#empty()}
   */
  public static Optional<MailboxItemStatus> parse(String raw) {
    if (raw == null || raw.isBlank()) {
      return Optional.empty();
    }
    String normalized = raw.trim().toUpperCase(Locale.ROOT);
    if ("LEASED".equals(normalized)) {
      return Optional.of(CLAIMED);
    }
    for (MailboxItemStatus status : values()) {
      if (status.name().equals(normalized)) {
        return Optional.of(status);
      }
    }
    return Optional.empty();
  }
}

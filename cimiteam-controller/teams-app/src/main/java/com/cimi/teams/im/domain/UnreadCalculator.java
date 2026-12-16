package com.cimi.teams.im.domain;

import java.util.Objects;

/**
 * 未读数与已读游标领域计算器（IM-003 / IM-032 / R9 / R14）。
 *
 * <p>核心规则：
 *
 * <ul>
 *   <li>未读数 = {@code max(0, lastSeq - lastReadSeq)}，上限为 99；超过 99 时返回 {@code (99, true)}。
 *   <li>客户端 {@code READ} 上报钳位：{@code LEAST(GREATEST(oldReadSeq, reportedSeq), lastSeq)}（R9）。
 *   <li>发送者发消息后自身游标推进：{@code GREATEST(oldReadSeq, newMessageSeq)}（R9）。
 * </ul>
 */
public final class UnreadCalculator {

  /** 展示未读数上限（IM-003 / IM-032）。 */
  public static final int MAX_UNREAD_DISPLAY = 99;

  private UnreadCalculator() {}

  /**
   * 按会话最新序号与成员已读序号计算未读数与溢出标记。
   *
   * @param conversationLastSeq 会话当前最大消息序号
   * @param memberLastReadSeq 成员已读序号
   * @return 未读数结果（0..99 与溢出标记）
   */
  public static UnreadCount calculateUnread(long conversationLastSeq, long memberLastReadSeq) {
    long rawUnread = Math.max(0L, conversationLastSeq - memberLastReadSeq);
    return capCount(rawUnread);
  }

  /**
   * 对任意原始计数应用 99 上限规则。
   *
   * @param rawCount 原始未读计数
   * @return 截断后的未读数与溢出标记
   */
  public static UnreadCount capCount(long rawCount) {
    if (rawCount <= 0L) {
      return new UnreadCount(0, false);
    }
    if (rawCount > MAX_UNREAD_DISPLAY) {
      return new UnreadCount(MAX_UNREAD_DISPLAY, true);
    }
    return new UnreadCount((int) rawCount, false);
  }

  /**
   * 按 R9 规则计算客户端上报已读后的最终游标：{@code LEAST(GREATEST(oldReadSeq, reportedSeq), lastSeq)}。
   *
   * @param currentReadSeq 当前已持久化游标
   * @param reportedSeq 客户端上报的已读序号
   * @param conversationLastSeq 会话当前最新序号
   * @return 防回退、防越界后的新游标
   */
  public static long clampReportedReadSeq(
      long currentReadSeq, long reportedSeq, long conversationLastSeq) {
    long safeLastSeq = Math.max(0L, conversationLastSeq);
    long advanced = Math.max(Math.max(0L, currentReadSeq), Math.max(0L, reportedSeq));
    return Math.min(advanced, safeLastSeq);
  }

  /**
   * 按 R9 规则计算发送消息后发送者本人的新游标：{@code GREATEST(oldReadSeq, newMessageSeq)}。
   *
   * @param currentReadSeq 当前已读游标
   * @param newMessageSeq 新发送消息的序号
   * @return 推进后的游标
   */
  public static long advanceSenderCursor(long currentReadSeq, long newMessageSeq) {
    return Math.max(Math.max(0L, currentReadSeq), Math.max(0L, newMessageSeq));
  }

  /**
   * 计算成员在该会话中可见消息的最小序号下界。
   *
   * @param visibility 会话历史可见性策略
   * @param joinedSeq 成员加入（或重入）时的会话序号
   * @return 可见消息的最小序号（{@code ALL} 为 0，{@code SINCE_JOIN} 为 {@code joinedSeq}）
   */
  public static long effectiveMinVisibleSeq(HistoryVisibility visibility, long joinedSeq) {
    Objects.requireNonNull(visibility, "visibility must not be null");
    if (visibility == HistoryVisibility.SINCE_JOIN) {
      return Math.max(0L, joinedSeq);
    }
    return 0L;
  }
}

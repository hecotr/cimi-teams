package com.cimi.teams.im.api;

/**
 * 全局未读汇总 DTO（IM-032，遵循 99 上限规则）。
 *
 * @param totalUnread 全部会话未读总数（上限 99）
 * @param totalOverflow 全部会话未读总数是否超过 99
 * @param mentionUnread @我 未读总数（上限 99）
 * @param mentionOverflow @我 未读总数是否超过 99
 */
public record UnreadSummaryDto(
    int totalUnread, boolean totalOverflow, int mentionUnread, boolean mentionOverflow) {}

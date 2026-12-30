package com.cimi.teams.search.api;

import java.util.List;

/**
 * 会话内消息搜索结果 DTO（SR-002 / SR-004）。
 *
 * @param conversationId 会话 ID
 * @param keyword 规范化后的查询关键词
 * @param items 命中的消息列表
 * @param totalMatched 当前窗口内命中的消息总数
 * @param scannedToSeq 本次搜索已扫描到的最大消息序号
 * @param hasMore 会话内是否仍有未扫描的后续消息
 */
public record MessageSearchResultDto(
    String conversationId,
    String keyword,
    List<MessageSearchItemDto> items,
    int totalMatched,
    long scannedToSeq,
    boolean hasMore) {}

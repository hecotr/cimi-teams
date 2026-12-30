package com.cimi.teams.search.api;

import java.time.LocalDateTime;

/**
 * 会话内消息搜索命中条目 DTO（SR-002 / SR-004）。
 *
 * <p>保留 {@code seq} 与 {@code conversationId}，支撑前端从搜索结果直接跳转定位至原消息位置（SR-004）。
 *
 * @param messageId 消息主键 ID
 * @param conversationId 所属会话 ID
 * @param seq 会话内序号（跳转定位锚点）
 * @param senderMemberId 发送者团队成员 ID（系统消息为空）
 * @param senderType 发送者类型
 * @param type 消息类型
 * @param contentText 原始纯文本内容
 * @param snippet 截断后的关键词上下文摘要
 * @param createTime 创建时间（北京时间）
 */
public record MessageSearchItemDto(
    String messageId,
    String conversationId,
    long seq,
    String senderMemberId,
    String senderType,
    String type,
    String contentText,
    String snippet,
    LocalDateTime createTime) {}

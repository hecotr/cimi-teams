package com.cimi.teams.task.api;

import java.time.LocalDateTime;

/**
 * 任务来源消息视图 DTO（TW-031 / R12）。
 *
 * <p>当源消息被撤回后，仍保留关联并返回 {@code status = "RECALLED"}。
 *
 * @param messageId 源消息 ID
 * @param conversationId 源会话 ID
 * @param seq 源消息序号（不可用时为 {@code null}）
 * @param senderMemberId 发送者成员 ID
 * @param contentText 文本摘要（已撤回时为 {@code null}）
 * @param status 消息状态（{@code NORMAL} / {@code RECALLED}）
 * @param createTime 消息创建时间
 */
public record SourceMessageDto(
    String messageId,
    String conversationId,
    Long seq,
    String senderMemberId,
    String contentText,
    String status,
    LocalDateTime createTime) {}

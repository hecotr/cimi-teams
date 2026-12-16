package com.cimi.teams.im.api;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * 流式草稿完整快照 DTO（供断线续看与跳号补齐，R5 / R6）。
 *
 * @param draftId 流式草稿 ID
 * @param activationId 所属 Activation ID
 * @param conversationId 所属会话 ID
 * @param senderMemberId 发送者 Agent 成员 ID
 * @param replyToMessageId 回复引用的消息 ID
 * @param attempt 尝试序号
 * @param lastDeltaSeq 当前最大增量序号
 * @param accumulatedText 已累计的文本内容
 * @param tools 工具调用进度列表
 * @param planEntries Agent 执行计划条目列表
 * @param active 是否仍在进行中
 * @param updatedAt 最近更新时间（UTC）
 */
public record StreamSnapshotDto(
    String draftId,
    String activationId,
    String conversationId,
    String senderMemberId,
    String replyToMessageId,
    int attempt,
    long lastDeltaSeq,
    String accumulatedText,
    List<Map<String, Object>> tools,
    List<Map<String, Object>> planEntries,
    boolean active,
    Instant updatedAt) {}

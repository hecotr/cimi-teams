package com.cimi.teams.im.api;

/**
 * 进行中的流式草稿摘要 DTO（供 WebSocket {@code SUB_ACK.activeDrafts} 返回，R5）。
 *
 * @param draftId 流式草稿 ID
 * @param activationId 所属 Activation ID
 * @param senderMemberId 发送者 Agent 成员 ID
 * @param attempt 尝试序号（从 1 递增）
 * @param lastDeltaSeq 当前已发送的最大增量序号
 */
public record ActiveDraftDto(
    String draftId, String activationId, String senderMemberId, int attempt, long lastDeltaSeq) {}

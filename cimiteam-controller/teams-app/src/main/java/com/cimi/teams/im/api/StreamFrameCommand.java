package com.cimi.teams.im.api;

import java.util.List;
import java.util.Map;

/**
 * 发布流式草稿帧命令（{@code STREAM_START/DELTA/TOOL/PLAN/END/ABORT}，R5/R6）。
 *
 * @param frameType 帧类型（{@code STREAM_START} / {@code STREAM_DELTA} / {@code STREAM_TOOL} / {@code
 *     STREAM_PLAN} / {@code STREAM_END} / {@code STREAM_ABORT}）
 * @param conversationId 会话 ID
 * @param draftId 流式草稿 ID
 * @param activationId Activation ID
 * @param senderMemberId Agent 成员 ID
 * @param attempt 尝试序号（从 1 递增）
 * @param replyToMessageId 回复引用的消息 ID（{@code STREAM_START} 时使用）
 * @param deltaText 增量文本（{@code STREAM_DELTA} 时使用）
 * @param toolCallId 工具调用 ID（{@code STREAM_TOOL} 时使用）
 * @param toolTitle 工具标题（{@code STREAM_TOOL} 时使用）
 * @param toolKind 工具类别（{@code STREAM_TOOL} 时使用）
 * @param toolStatus 工具状态（{@code running/completed/failed}）
 * @param planEntries 执行计划条目列表（{@code STREAM_PLAN} 时使用）
 * @param posted 是否发布了正式消息（{@code STREAM_END} 时使用）
 * @param abortReason 中止原因（{@code STREAM_ABORT} 时使用）
 * @param finalMessage 终结时关联的正式消息（可为 {@code null}）
 */
public record StreamFrameCommand(
    String frameType,
    String conversationId,
    String draftId,
    String activationId,
    String senderMemberId,
    int attempt,
    String replyToMessageId,
    String deltaText,
    String toolCallId,
    String toolTitle,
    String toolKind,
    String toolStatus,
    List<Map<String, Object>> planEntries,
    boolean posted,
    String abortReason,
    MessageDto finalMessage) {}

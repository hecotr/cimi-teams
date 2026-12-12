package com.cimi.teams.im.domain;

/**
 * 流式草稿终止映射结果（R6）。
 *
 * @param frameType 应下发的终结帧类型（{@link StreamFrameType#STREAM_END} 或 {@link
 *     StreamFrameType#STREAM_ABORT}）
 * @param posted 仅 {@code STREAM_END} 有效：是否发布了正式消息
 * @param abortReason 仅 {@code STREAM_ABORT} 有效：中止原因
 * @param shouldPersistInterruptedMessage 是否应将已产生的部分文本落为 {@code interrupted=true} 正式消息
 */
public record StreamTerminationResult(
    StreamFrameType frameType,
    boolean posted,
    StreamAbortReason abortReason,
    boolean shouldPersistInterruptedMessage) {}

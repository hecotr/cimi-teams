package com.cimi.teams.mailbox.api;

import java.time.LocalDateTime;

/**
 * Turn 终态提交命令（对应 gRPC {@code CompleteTurnRequest}，遵循 R6 / R7 / R18 / R19 / R21）。
 *
 * @param activationId Activation ID
 * @param fencingToken 领取时签发的 fencing token
 * @param outcome Turn 终态（{@code SUCCEEDED} / {@code FAILED} / {@code CANCELLED} / {@code YIELDED}）
 * @param stopReason ACP 停止原因（如 {@code end_turn} / {@code cancelled} / {@code max_tokens}）
 * @param finalText 累积的最终输出 Markdown 文本
 * @param retryable 失败是否可重试
 * @param errorCode 错误码（可选）
 * @param errorMessage 错误详情（可选）
 * @param inputTokens 输入 Token 数
 * @param cachedTokens 命中缓存的输入 Token 数，已计入输入用量
 * @param outputTokens 输出 Token 数
 * @param durationMs 总耗时（毫秒）
 * @param activeExecMs 不含等待的活跃执行时长（毫秒，R7）
 * @param waitDurationMs 等待人工审批/事件的墙钟时长（毫秒，R7）
 * @param model 模型标识
 * @param consumedSeq 本次注入后的 IM 消息消费游标（R19）
 * @param endedAt 结束时间（北京时间，可选）
 * @param draftId 流式草稿 ID（R6）
 * @param attempt 尝试序号（R6）
 * @param yieldKind 合作式让出类型（{@code NONE} / {@code YIELD_CHECKPOINT} / {@code YIELD_SUSPEND} / {@code
 *     YIELD_WAIT_EVENT}）
 */
public record CompleteTurnCommand(
    String activationId,
    long fencingToken,
    String outcome,
    String stopReason,
    String finalText,
    boolean retryable,
    String errorCode,
    String errorMessage,
    long inputTokens,
    long outputTokens,
    long cachedTokens,
    long durationMs,
    long activeExecMs,
    long waitDurationMs,
    String model,
    long consumedSeq,
    LocalDateTime endedAt,
    String draftId,
    int attempt,
    String yieldKind) {}

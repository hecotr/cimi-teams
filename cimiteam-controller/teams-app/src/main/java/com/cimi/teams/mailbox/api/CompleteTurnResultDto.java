package com.cimi.teams.mailbox.api;

/**
 * Turn 终态提交结果 DTO（对应 gRPC {@code CompleteTurnResponse}，R7 幂等返回）。
 *
 * @param finalMessageId 落库的正式输出消息 ID（无输出时可为空）
 * @param finalMessageSeq 正式输出消息在会话内的序号（无输出时为 0）
 * @param deduplicated 是否因 Activation 已进入终态而命中 CAS 幂等重放（R7）
 */
public record CompleteTurnResultDto(
    String finalMessageId, long finalMessageSeq, boolean deduplicated) {}

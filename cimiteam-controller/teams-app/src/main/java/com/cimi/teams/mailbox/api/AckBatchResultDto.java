package com.cimi.teams.mailbox.api;

/**
 * 批量确认待办结果 DTO（对应 gRPC {@code AckBatchResponse}）。
 *
 * @param hasMoreReady 该成员会话是否仍有到期或待领的 {@code READY} 待办
 */
public record AckBatchResultDto(boolean hasMoreReady) {}

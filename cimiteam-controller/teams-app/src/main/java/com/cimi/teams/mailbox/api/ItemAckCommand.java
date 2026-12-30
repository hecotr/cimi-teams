package com.cimi.teams.mailbox.api;

/**
 * 单条待办确认命令（对应 gRPC {@code ItemAck}）。
 *
 * @param itemId 待办 ID
 * @param result 确认结果（{@code DONE} / {@code SKIPPED} / {@code FAILED_RETRYABLE} / {@code FAILED}）
 * @param note 备注说明（可选）
 */
public record ItemAckCommand(String itemId, String result, String note) {}

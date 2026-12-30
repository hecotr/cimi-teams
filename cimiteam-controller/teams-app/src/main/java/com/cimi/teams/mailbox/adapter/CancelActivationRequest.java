package com.cimi.teams.mailbox.adapter;

/**
 * 取消进行中 Activation 的 REST 请求体（对应 {@code POST /api/v1/activations/{id}:cancel}，R27）。
 *
 * @param reason 取消原因（可选）
 */
public record CancelActivationRequest(String reason) {}

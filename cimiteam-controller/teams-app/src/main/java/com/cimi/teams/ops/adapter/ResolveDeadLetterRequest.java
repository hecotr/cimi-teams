package com.cimi.teams.ops.adapter;

/**
 * 死信标记已解决 HTTP 请求体（OPS-005）。
 *
 * @param resolutionStatus 可选目标终态（{@code RESOLVED} / {@code REPLAYED} / {@code IGNORED}，为空默认 {@code
 *     RESOLVED}）
 */
public record ResolveDeadLetterRequest(String resolutionStatus) {}

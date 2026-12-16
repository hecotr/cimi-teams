package com.cimi.teams.mailbox.api;

import java.time.LocalDateTime;

/**
 * 工具权限请求结果 DTO（对应 gRPC {@code RequestPermissionResponse}，R21）。
 *
 * @param status 票据状态（{@code DECIDED} / {@code PENDING}）
 * @param decision 决策结果（{@code status=DECIDED} 时有值）
 * @param source 决策来源（{@code PLATFORM_DENY} / {@code AGENT_POLICY} / {@code SESSION_RULE} / {@code
 *     HUMAN} / {@code TIMEOUT} / {@code VOIDED}）
 * @param todoId 真人待办 ID（{@code status=PENDING} 时有值）
 * @param expiresAt 超时截止时间（{@code status=PENDING} 时有值）
 */
public record PermissionRequestResultDto(
    String status, String decision, String source, String todoId, LocalDateTime expiresAt) {}

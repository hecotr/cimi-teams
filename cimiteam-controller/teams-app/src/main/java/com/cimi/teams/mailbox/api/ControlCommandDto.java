package com.cimi.teams.mailbox.api;

/**
 * 下发给 Worker 的控制命令 DTO（经 Redis {@code ctl:worker:{workerId}} 跨实例路由并由 {@code
 * ControlService.WatchControls} 推送，R17）。
 *
 * @param commandId 命令唯一 ID
 * @param type 命令类型（{@code CANCEL_ACTIVATION} / {@code CLOSE_MEMBER_SESSION} / {@code
 *     REVOKE_CREDENTIAL} / {@code PERMISSION_DECIDED}）
 * @param workerId 目标 Worker ID
 * @param activationId 关联 Activation ID（可选）
 * @param memberSessionId 关联成员会话 ID（可选）
 * @param reason 原因说明（可选）
 * @param todoId 权限决策关联待办 ID（{@code PERMISSION_DECIDED} 时填充）
 * @param toolCallId 权限决策关联工具调用 ID（{@code PERMISSION_DECIDED} 时填充）
 * @param permissionDecision 权限决策取值（{@code ALLOW_ONCE} / {@code ALLOW_ALWAYS} / {@code REJECT_ONCE}
 *     / {@code REJECT_ALWAYS}）
 * @param permissionSource 权限决策来源（{@code HUMAN} / {@code TIMEOUT} / {@code VOIDED}）
 */
public record ControlCommandDto(
    String commandId,
    String type,
    String workerId,
    String activationId,
    String memberSessionId,
    String reason,
    String todoId,
    String toolCallId,
    String permissionDecision,
    String permissionSource) {}

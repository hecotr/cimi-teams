package com.cimi.teams.mailbox.api;

/**
 * 工具权限决策补查结果 DTO（对应 gRPC {@code GetPermissionDecisionResponse}，R17 / R21）。
 *
 * @param status 票据状态（{@code PENDING} / {@code DECIDED}）
 * @param decision 决策结果（{@code status=DECIDED} 时有值，作废时可为空）
 * @param source 决策来源（含 {@code VOIDED}，R21）
 */
public record PermissionDecisionQueryResultDto(String status, String decision, String source) {}

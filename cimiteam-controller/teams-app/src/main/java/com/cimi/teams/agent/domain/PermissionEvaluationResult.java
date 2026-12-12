package com.cimi.teams.agent.domain;

/**
 * 工具权限求值引擎输出结果。
 *
 * @param status 决策状态：{@link PermissionDecisionStatus#DECIDED} 或 {@link
 *     PermissionDecisionStatus#PENDING}
 * @param decision 决策结果值（{@code status=PENDING} 时为 {@code null}）
 * @param source 决策来源（{@link PermissionDecisionSource}）
 * @param matchedPattern 命中的匹配模式（可选，用于审计与调试）
 */
public record PermissionEvaluationResult(
    PermissionDecisionStatus status,
    PermissionDecisionValue decision,
    PermissionDecisionSource source,
    String matchedPattern) {}

package com.cimi.teams.agent.api;

/**
 * 工具权限策略评估命令（对应 gRPC {@code PermissionService.RequestPermission} 入参）。
 *
 * @param agentDefinitionId Agent 定义 ID
 * @param agentDefinitionVersionNo 可选的 Agent 定义版本号（为空时使用当前最新版本）
 * @param activationId 当前 Activation ID
 * @param memberSessionId 当前成员会话 ID（会话级记住规则的作用域）
 * @param toolCallId 执行提供方给出的工具调用 ID（与 {@code activationId} 构成幂等键）
 * @param toolKind 工具类型（如 {@code bash}、{@code edit}、{@code webfetch}）
 * @param toolTitle 工具调用标题（可选）
 * @param argsDigest 脱敏后的参数摘要（可选，落库限长 2000 字）
 * @param rulePatternHint Worker 侧建议写入会话规则的匹配模式提示（R21，落入 {@code pattern_hint}）
 * @param todoId 可选的外部预设待办 ID（需转人工时若未提供则由服务生成 32 位 UUID）
 */
public record EvaluatePermissionCommand(
    String agentDefinitionId,
    Integer agentDefinitionVersionNo,
    String activationId,
    String memberSessionId,
    String toolCallId,
    String toolKind,
    String toolTitle,
    String argsDigest,
    String rulePatternHint,
    String todoId) {}

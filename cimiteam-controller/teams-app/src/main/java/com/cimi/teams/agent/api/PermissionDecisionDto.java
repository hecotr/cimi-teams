package com.cimi.teams.agent.api;

import java.time.LocalDateTime;

/**
 * 工具权限决策记录 DTO（映射 {@code agt_permission_decision}，含 R21 {@code patternHint} 与 {@code VOIDED} 状态）。
 *
 * @param id 决策记录 ID
 * @param activationId Activation ID
 * @param memberSessionId 成员会话 ID
 * @param toolCallId 工具调用 ID
 * @param toolKind 工具类型
 * @param toolTitle 工具调用标题
 * @param argsDigest 脱敏后的参数摘要
 * @param patternHint 建议写入会话规则的匹配模式提示（R21）
 * @param status 票据状态（{@code DECIDED} / {@code PENDING}）
 * @param decision 决策结果（{@code ALLOW_ONCE} / {@code ALLOW_ALWAYS} / {@code REJECT_ONCE} / {@code
 *     REJECT_ALWAYS}；等待人工或作废时为空）
 * @param source 决策来源（{@code PLATFORM_DENY} / {@code AGENT_POLICY} / {@code SESSION_RULE} / {@code
 *     HUMAN} / {@code TIMEOUT} / {@code VOIDED}）
 * @param todoId 转人工时关联的真人待办 ID
 * @param decidedBy 人工决策人用户 ID
 * @param requestedAt 请求时间（北京时间）
 * @param decidedAt 决出/作废时间（北京时间）
 */
public record PermissionDecisionDto(
    String id,
    String activationId,
    String memberSessionId,
    String toolCallId,
    String toolKind,
    String toolTitle,
    String argsDigest,
    String patternHint,
    String status,
    String decision,
    String source,
    String todoId,
    String decidedBy,
    LocalDateTime requestedAt,
    LocalDateTime decidedAt) {}

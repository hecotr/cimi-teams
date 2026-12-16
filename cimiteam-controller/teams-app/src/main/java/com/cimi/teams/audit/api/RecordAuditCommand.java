package com.cimi.teams.audit.api;

/**
 * 审计日志记录命令（对应 {@code aud_audit_log}，AD-009）。
 *
 * @param actorId 操作人 ID（可空，系统任务时可填 {@code system}）
 * @param actorType 操作人类型（{@code USER}/{@code AGENT}/{@code SYSTEM}，必填）
 * @param actorName 操作人展示名（冗余，便于查询展示，可选）
 * @param action 动作编码（如 {@code team.member.remove}、{@code todo.decide}，必填）
 * @param resourceType 资源类型（必填）
 * @param resourceId 资源 ID（可选）
 * @param teamId 所属团队 ID（可选）
 * @param summary 变更摘要（已脱敏，最大 1024 字符，可选）
 * @param clientIp 客户端 IP（可选）
 * @param source 调用来源（{@code WEB}/{@code MCP}/{@code GRPC}/{@code SYSTEM}，必填）
 * @param traceId 分布式追踪 Trace ID（可选）
 * @param result 执行结果（{@code SUCCESS}/{@code DENIED}/{@code FAILED}，必填）
 */
public record RecordAuditCommand(
    String actorId,
    String actorType,
    String actorName,
    String action,
    String resourceType,
    String resourceId,
    String teamId,
    String summary,
    String clientIp,
    String source,
    String traceId,
    String result) {}

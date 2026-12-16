package com.cimi.teams.audit.api;

import java.time.LocalDateTime;

/**
 * 审计日志数据传输对象（对应 {@code aud_audit_log}，AD-009）。
 *
 * @param id 审计日志主键 ID
 * @param actorId 操作人 ID
 * @param actorType 操作人类型（{@code USER}/{@code AGENT}/{@code SYSTEM}）
 * @param actorName 操作人展示名
 * @param action 动作编码
 * @param resourceType 资源类型
 * @param resourceId 资源 ID
 * @param teamId 所属团队 ID
 * @param summary 变更摘要（已脱敏）
 * @param clientIp 客户端 IP
 * @param source 调用来源（{@code WEB}/{@code MCP}/{@code GRPC}/{@code SYSTEM}）
 * @param traceId 分布式追踪 Trace ID
 * @param result 执行结果（{@code SUCCESS}/{@code DENIED}/{@code FAILED}）
 * @param createTime 记录时间（北京时间）
 */
public record AuditLogDto(
    String id,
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
    String result,
    LocalDateTime createTime) {}

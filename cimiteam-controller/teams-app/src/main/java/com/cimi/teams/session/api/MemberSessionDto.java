package com.cimi.teams.session.api;

import java.time.LocalDateTime;

/**
 * Agent 成员会话 DTO（对外公开契约）。
 *
 * <p>出于安全边界考虑，不对外暴露 {@code mcp_credential_hash} 字段。
 *
 * @param id 成员会话 ID
 * @param teamSessionId 所属协作会话 ID
 * @param teamMemberId Agent 团队成员 ID
 * @param agentDefinitionVersionId 使用的 Agent 定义版本标识
 * @param providerCode 执行提供方编码（如 {@code OPENCODE_ACP}）
 * @param providerSessionId 执行提供方的会话 ID（如 ACP {@code sessionId}）
 * @param status 成员会话状态（{@code ACTIVE} / {@code PAUSED} / {@code CLOSED}）
 * @param pausedReason 暂停原因
 * @param credentialWorkerId 当前 MCP 凭证绑定的 Worker ID（R24）
 * @param credentialIssuedAt 当前 MCP 凭证签发时间
 * @param credentialExpiresAt 当前 MCP 凭证过期时间
 * @param credentialRevokedAt 当前 MCP 凭证吊销时间
 * @param consumedSeq 已注入上下文的 IM 消息消费游标（R19）
 * @param lastTurnAt 最近一次完成 Turn 的时间
 * @param isolatedReason 隔离或关闭原因
 * @param version 乐观锁版本号
 * @param createTime 创建时间（北京时间）
 * @param updateTime 最后修改时间（北京时间）
 */
public record MemberSessionDto(
    String id,
    String teamSessionId,
    String teamMemberId,
    String agentDefinitionVersionId,
    String providerCode,
    String providerSessionId,
    String status,
    String pausedReason,
    String credentialWorkerId,
    LocalDateTime credentialIssuedAt,
    LocalDateTime credentialExpiresAt,
    LocalDateTime credentialRevokedAt,
    long consumedSeq,
    LocalDateTime lastTurnAt,
    String isolatedReason,
    Integer version,
    LocalDateTime createTime,
    LocalDateTime updateTime) {}

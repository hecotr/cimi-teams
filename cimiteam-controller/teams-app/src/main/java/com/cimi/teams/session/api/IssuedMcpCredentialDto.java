package com.cimi.teams.session.api;

import java.time.LocalDateTime;

/**
 * MCP 短期凭证签发结果 DTO（对外公开契约）。
 *
 * <p>{@code rawToken} 仅在签发时返回一次，持久化层只保存其 SHA-256 哈希与绑定的 {@code workerId}（R24）。
 *
 * @param memberSessionId 成员会话 ID
 * @param teamSessionId 所属协作会话 ID
 * @param teamMemberId Agent 团队成员 ID
 * @param workerId 绑定的租约持有者 Worker ID（R24）
 * @param rawToken 原始 MCP 短期凭证（放入 {@code Authorization: Bearer <rawToken>}）
 * @param issuedAt 签发时间（北京时间）
 * @param expiresAt 过期时间（北京时间）
 */
public record IssuedMcpCredentialDto(
    String memberSessionId,
    String teamSessionId,
    String teamMemberId,
    String workerId,
    String rawToken,
    LocalDateTime issuedAt,
    LocalDateTime expiresAt) {}

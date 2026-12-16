package com.cimi.teams.session.api;

import java.time.LocalDateTime;

/**
 * MCP 凭证校验通过后的调用者身份主体 DTO（对外公开契约）。
 *
 * @param memberSessionId 成员会话 ID
 * @param teamSessionId 所属协作会话 ID
 * @param teamId 所属团队 ID
 * @param teamMemberId Agent 团队成员 ID
 * @param workerId 绑定的租约持有者 Worker ID（R24）
 * @param providerCode 执行提供方编码
 * @param expiresAt 凭证过期时间
 */
public record McpCredentialPrincipalDto(
    String memberSessionId,
    String teamSessionId,
    String teamId,
    String teamMemberId,
    String workerId,
    String providerCode,
    LocalDateTime expiresAt) {}

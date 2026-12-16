package com.cimi.teams.mailbox.api;

/**
 * 成员会话 MCP 端点与凭证签发结果 DTO（对应 gRPC {@code IssueMcpCredentialResponse}，R24）。
 *
 * @param mcpUrl Teams MCP Server Streamable HTTP 地址
 * @param credential 原始短期凭证（放入 {@code Authorization: Bearer <credential>} 请求头）
 */
public record IssuedMcpEndpointDto(String mcpUrl, String credential) {}

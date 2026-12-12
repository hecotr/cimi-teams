package com.cimi.teams.iam.api;

/**
 * WebSocket 一次性连接票据签发结果（ACC-008）。
 *
 * <p>对齐 {@code phase1-api.md §2 POST /ws/ticket} 响应体结构。
 *
 * @param ticket 一次性连接票据
 * @param expiresIn 有效期（秒，默认 30）
 * @param url WebSocket 接入地址
 */
public record WsTicketIssueResult(String ticket, long expiresIn, String url) {}

package com.cimi.teams.notification.api;

/**
 * 未读站内通知计数响应 DTO（遵循 99 上限规则，对齐 {@code phase1-api.md §13}）。
 *
 * @param unreadCount 截断后的未读数（最大 99）
 * @param unreadOverflow 是否超过 99 上限
 * @param displayText 角标展示文案（如 {@code "12"} 或 {@code "99+"}）
 */
public record UnreadCountDto(int unreadCount, boolean unreadOverflow, String displayText) {}

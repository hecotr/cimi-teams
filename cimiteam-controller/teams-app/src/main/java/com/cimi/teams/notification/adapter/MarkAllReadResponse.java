package com.cimi.teams.notification.adapter;

/**
 * 全部标记已读操作响应体。
 *
 * @param updatedCount 本次标记为已读的通知条数
 */
public record MarkAllReadResponse(int updatedCount) {}

package com.cimi.teams.notification.api;

/**
 * 发送站内通知命令（跨模块通过 {@link NotificationFacade#sendNotification} 调用）。
 *
 * @param userId 接收人用户 ID（必填）
 * @param category 通知类别（{@code TODO}/{@code MENTION}/{@code TASK}/{@code APPROVAL}/{@code SYSTEM}）
 * @param type 通知细分类型（如 {@code TODO_ASSIGNED}、{@code MENTIONED}、{@code TASK_STATUS} 等）
 * @param priority 优先级（{@code NORMAL}/{@code HIGH}/{@code URGENT}，为空时默认 {@code NORMAL}）
 * @param title 通知标题（非空，≤ 256 字符）
 * @param body 通知正文（非空，≤ 1024 字符）
 * @param refType 可选关联业务对象类型（{@code TODO}/{@code MESSAGE}/{@code TASK}/{@code TEAM}）
 * @param refId 可选关联业务对象 ID
 * @param link 可选前端跳转路径
 */
public record SendNotificationCommand(
    String userId,
    String category,
    String type,
    String priority,
    String title,
    String body,
    String refType,
    String refId,
    String link) {}

package com.cimi.teams.notification.api;

import java.time.LocalDateTime;

/**
 * 站内通知数据传输对象。
 *
 * @param id 通知主键 ID
 * @param userId 接收人用户 ID
 * @param category 通知类别
 * @param type 通知细分类型
 * @param priority 通知优先级
 * @param title 通知标题
 * @param body 通知正文
 * @param refType 关联业务对象类型
 * @param refId 关联业务对象 ID
 * @param link 前端跳转路径
 * @param read 是否已读
 * @param readAt 已读时间（未读时为 {@code null}）
 * @param createTime 创建时间（北京时间）
 */
public record NotificationDto(
    String id,
    String userId,
    String category,
    String type,
    String priority,
    String title,
    String body,
    String refType,
    String refId,
    String link,
    boolean read,
    LocalDateTime readAt,
    LocalDateTime createTime) {}

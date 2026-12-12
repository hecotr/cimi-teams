package com.cimi.teams.notification.api;

import com.cimi.teams.platform.core.event.DomainEvent;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;
import java.util.Objects;

/**
 * 站内通知已创建领域事件（NT-003）。
 *
 * <p>当新的站内通知持久化成功后发布，供下游 WebSocket 网关订阅并向在线接收人实时推送 {@code NOTIFY} 帧（对齐 {@code phase1-api.md §17}）。
 *
 * @param eventId 事件唯一 ID
 * @param notificationId 通知主键 ID
 * @param userId 接收人用户 ID
 * @param category 通知类别
 * @param type 通知细分类型
 * @param priority 通知优先级
 * @param title 通知标题
 * @param refType 关联业务对象类型
 * @param refId 关联业务对象 ID
 * @param link 前端跳转路径
 * @param occurredAt 事件发生时间（UTC）
 */
public record NotificationCreatedEvent(
    String eventId,
    String notificationId,
    String userId,
    String category,
    String type,
    String priority,
    String title,
    String refType,
    String refId,
    String link,
    Instant occurredAt)
    implements DomainEvent {

  /** 领域事件类型常量。 */
  public static final String EVENT_TYPE = "notification.created";

  /** 紧凑构造器：校验关键字段非空。 */
  public NotificationCreatedEvent {
    Objects.requireNonNull(eventId, "eventId must not be null");
    Objects.requireNonNull(notificationId, "notificationId must not be null");
    Objects.requireNonNull(userId, "userId must not be null");
    Objects.requireNonNull(occurredAt, "occurredAt must not be null");
  }

  /**
   * 构造新的站内通知创建事件。
   *
   * @param notificationId 通知主键 ID
   * @param userId 接收人用户 ID
   * @param category 通知类别
   * @param type 通知细分类型
   * @param priority 通知优先级
   * @param title 通知标题
   * @param refType 关联业务对象类型
   * @param refId 关联业务对象 ID
   * @param link 前端跳转路径
   * @return 领域事件实例
   */
  public static NotificationCreatedEvent of(
      String notificationId,
      String userId,
      String category,
      String type,
      String priority,
      String title,
      String refType,
      String refId,
      String link) {
    return new NotificationCreatedEvent(
        IdGenerator.nextId(),
        notificationId,
        userId,
        category,
        type,
        priority,
        title,
        refType,
        refId,
        link,
        Instant.now());
  }

  @Override
  public String eventType() {
    return EVENT_TYPE;
  }

  @Override
  public String aggregateId() {
    return notificationId;
  }
}

package com.cimi.teams.platform.core.event;

import java.time.Instant;

/**
 * 领域事件基础契约接口。
 *
 * <p>所有跨模块发布的 Spring Modulith 进程内领域事件与 Outbox 持久化事件均应实现本接口，以统一事件标识、类型、发生时间与聚合根关联。
 */
public interface DomainEvent {

  /**
   * 获取全局唯一事件 ID（建议使用 {@code IdGenerator.nextId()}）。
   *
   * @return 事件 ID
   */
  String eventId();

  /**
   * 获取事件类型标识（例如 {@code task.created}、{@code message.sent}）。
   *
   * @return 事件类型
   */
  String eventType();

  /**
   * 获取事件发生的 UTC 时间戳。
   *
   * @return 事件发生时间
   */
  Instant occurredAt();

  /**
   * 获取事件所属聚合根 ID。
   *
   * @return 聚合根 ID
   */
  String aggregateId();
}

package com.cimi.teams.iam.api;

import com.cimi.teams.platform.core.event.DomainEvent;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;
import java.util.Objects;

/**
 * 用户停用领域事件（ACC-009）。
 *
 * <p>当用户被管理员手动停用或企业 IAM 同步为离职状态时发布，供 IM（强制 KICK 断开 WebSocket）、会话管理、待办升级人转交、个人委托撤销等下游模块订阅处理。
 *
 * @param eventId 全局唯一事件 ID（32 位无横线 UUID）
 * @param userId 被停用的用户 ID
 * @param username 被停用的用户登录名/工号
 * @param reason 停用原因
 * @param disabledBy 操作者 ID（管理员 userId 或 {@code system}）
 * @param occurredAt 事件发生时间（UTC）
 */
public record UserDisabledEvent(
    String eventId,
    String userId,
    String username,
    String reason,
    String disabledBy,
    Instant occurredAt)
    implements DomainEvent {

  /** 领域事件类型常量。 */
  public static final String EVENT_TYPE = "iam.user.disabled";

  /** 紧凑构造器：校验必填字段。 */
  public UserDisabledEvent {
    Objects.requireNonNull(eventId, "eventId must not be null");
    Objects.requireNonNull(userId, "userId must not be null");
    Objects.requireNonNull(occurredAt, "occurredAt must not be null");
  }

  /**
   * 便捷工厂方法，自动生成事件 ID。
   *
   * @param userId 被停用用户 ID
   * @param username 登录名/工号
   * @param reason 停用原因
   * @param disabledBy 操作者 ID
   * @param occurredAt 发生时间（UTC）
   * @return 新的 {@link UserDisabledEvent}
   */
  public static UserDisabledEvent of(
      String userId, String username, String reason, String disabledBy, Instant occurredAt) {
    return new UserDisabledEvent(
        IdGenerator.nextId(), userId, username, reason, disabledBy, occurredAt);
  }

  @Override
  public String eventType() {
    return EVENT_TYPE;
  }

  @Override
  public String aggregateId() {
    return userId;
  }
}

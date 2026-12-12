package com.cimi.teams.project.api;

import com.cimi.teams.platform.core.event.DomainEvent;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;
import java.util.Objects;

/**
 * 项目成员移除领域事件。
 *
 * <p>当成员被移出项目时发布，供 {@code org} 模块级联移出该项目下所有团队及审计记录消费。
 *
 * @param eventId 事件唯一 ID
 * @param projectId 项目 ID
 * @param removedUserId 被移除的用户 ID
 * @param operatorUserId 执行移除的操作人用户 ID
 * @param occurredAt 事件发生时间（UTC）
 */
public record ProjectMemberRemovedEvent(
    String eventId,
    String projectId,
    String removedUserId,
    String operatorUserId,
    Instant occurredAt)
    implements DomainEvent {

  /** 事件类型常量。 */
  public static final String EVENT_TYPE = "project.member.removed";

  /** 紧凑构造器：校验关键字段非空。 */
  public ProjectMemberRemovedEvent {
    Objects.requireNonNull(eventId, "eventId must not be null");
    Objects.requireNonNull(projectId, "projectId must not be null");
    Objects.requireNonNull(removedUserId, "removedUserId must not be null");
    Objects.requireNonNull(occurredAt, "occurredAt must not be null");
  }

  /**
   * 构造新的项目成员移除事件。
   *
   * @param projectId 项目 ID
   * @param removedUserId 被移除的用户 ID
   * @param operatorUserId 操作人用户 ID
   * @return 领域事件实例
   */
  public static ProjectMemberRemovedEvent of(
      String projectId, String removedUserId, String operatorUserId) {
    return new ProjectMemberRemovedEvent(
        IdGenerator.nextId(), projectId, removedUserId, operatorUserId, Instant.now());
  }

  @Override
  public String eventType() {
    return EVENT_TYPE;
  }

  @Override
  public String aggregateId() {
    return projectId;
  }
}

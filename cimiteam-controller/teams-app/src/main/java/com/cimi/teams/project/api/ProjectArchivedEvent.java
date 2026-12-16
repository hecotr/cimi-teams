package com.cimi.teams.project.api;

import com.cimi.teams.platform.core.event.DomainEvent;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;
import java.util.Objects;

/**
 * 项目归档领域事件。
 *
 * <p>当项目状态变更为 {@code ARCHIVED} 时发布，供下游模块（如审计、组织与查询投影）异步消费。
 *
 * @param eventId 事件唯一 ID
 * @param projectId 项目 ID
 * @param projectCode 项目编码
 * @param operatorUserId 执行归档的操作人用户 ID
 * @param occurredAt 事件发生时间（UTC）
 */
public record ProjectArchivedEvent(
    String eventId, String projectId, String projectCode, String operatorUserId, Instant occurredAt)
    implements DomainEvent {

  /** 事件类型常量。 */
  public static final String EVENT_TYPE = "project.archived";

  /** 紧凑构造器：校验关键字段非空。 */
  public ProjectArchivedEvent {
    Objects.requireNonNull(eventId, "eventId must not be null");
    Objects.requireNonNull(projectId, "projectId must not be null");
    Objects.requireNonNull(occurredAt, "occurredAt must not be null");
  }

  /**
   * 构造新的项目归档事件。
   *
   * @param projectId 项目 ID
   * @param projectCode 项目编码
   * @param operatorUserId 操作人用户 ID
   * @return 领域事件实例
   */
  public static ProjectArchivedEvent of(
      String projectId, String projectCode, String operatorUserId) {
    return new ProjectArchivedEvent(
        IdGenerator.nextId(), projectId, projectCode, operatorUserId, Instant.now());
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

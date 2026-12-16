package com.cimi.teams.org.api;

import com.cimi.teams.platform.core.event.DomainEvent;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;
import java.util.Objects;

/**
 * 团队创建领域事件。
 *
 * <p>供 {@code im}（创建默认群组）、{@code workspace}（初始化 Team Workspace）与 {@code audit} 等下游模块监听。
 *
 * @param eventId 事件唯一 ID
 * @param teamId 团队 ID
 * @param projectId 所属项目 ID
 * @param teamName 团队名称
 * @param ownerUserId 创建人（OWNER）用户 ID
 * @param ownerMemberId 创建人对应的团队成员 ID
 * @param versionId 初始 v1 配置版本 ID
 * @param occurredAt 事件发生时间（UTC）
 */
public record TeamCreatedEvent(
    String eventId,
    String teamId,
    String projectId,
    String teamName,
    String ownerUserId,
    String ownerMemberId,
    String versionId,
    Instant occurredAt)
    implements DomainEvent {

  /** 事件类型常量。 */
  public static final String EVENT_TYPE = "org.team.created";

  /** 紧凑构造器：校验关键字段非空。 */
  public TeamCreatedEvent {
    Objects.requireNonNull(eventId, "eventId must not be null");
    Objects.requireNonNull(teamId, "teamId must not be null");
    Objects.requireNonNull(projectId, "projectId must not be null");
    Objects.requireNonNull(ownerUserId, "ownerUserId must not be null");
    Objects.requireNonNull(occurredAt, "occurredAt must not be null");
  }

  /**
   * 构造新的团队创建领域事件。
   *
   * @param teamId 团队 ID
   * @param projectId 项目 ID
   * @param teamName 团队名称
   * @param ownerUserId 创建人用户 ID
   * @param ownerMemberId 创建人成员 ID
   * @param versionId 初始版本 ID
   * @return 领域事件实例
   */
  public static TeamCreatedEvent of(
      String teamId,
      String projectId,
      String teamName,
      String ownerUserId,
      String ownerMemberId,
      String versionId) {
    return new TeamCreatedEvent(
        IdGenerator.nextId(),
        teamId,
        projectId,
        teamName,
        ownerUserId,
        ownerMemberId,
        versionId,
        Instant.now());
  }

  @Override
  public String eventType() {
    return EVENT_TYPE;
  }

  @Override
  public String aggregateId() {
    return teamId;
  }
}

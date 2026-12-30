package com.cimi.teams.org.api;

import com.cimi.teams.platform.core.event.DomainEvent;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;
import java.util.Objects;

/**
 * 团队归档领域事件。
 *
 * <p>供 {@code im}（会话转为只读并广播 {@code CONV_UPDATED}）、{@code session}（吊销 MCP 凭证）与 {@code audit} 模块监听。
 *
 * @param eventId 事件唯一 ID
 * @param teamId 团队 ID
 * @param projectId 所属项目 ID
 * @param operatorUserId 执行归档的操作人用户 ID
 * @param occurredAt 事件发生时间（UTC）
 */
public record TeamArchivedEvent(
    String eventId, String teamId, String projectId, String operatorUserId, Instant occurredAt)
    implements DomainEvent {

  /** 事件类型常量。 */
  public static final String EVENT_TYPE = "org.team.archived";

  /** 紧凑构造器：校验关键字段非空。 */
  public TeamArchivedEvent {
    Objects.requireNonNull(eventId, "eventId must not be null");
    Objects.requireNonNull(teamId, "teamId must not be null");
    Objects.requireNonNull(projectId, "projectId must not be null");
    Objects.requireNonNull(occurredAt, "occurredAt must not be null");
  }

  /**
   * 构造新的团队归档领域事件。
   *
   * @param teamId 团队 ID
   * @param projectId 项目 ID
   * @param operatorUserId 操作人用户 ID
   * @return 领域事件实例
   */
  public static TeamArchivedEvent of(String teamId, String projectId, String operatorUserId) {
    return new TeamArchivedEvent(
        IdGenerator.nextId(), teamId, projectId, operatorUserId, Instant.now());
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

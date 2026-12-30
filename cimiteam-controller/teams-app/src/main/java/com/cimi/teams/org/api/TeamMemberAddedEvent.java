package com.cimi.teams.org.api;

import com.cimi.teams.platform.core.event.DomainEvent;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;
import java.util.Objects;

/**
 * 团队成员添加领域事件。
 *
 * <p>供 {@code im}（自动加入默认群组会话）与 {@code audit} 模块监听。
 *
 * @param eventId 事件唯一 ID
 * @param teamId 团队 ID
 * @param projectId 所属项目 ID
 * @param memberId 新增成员 ID
 * @param memberType 成员类型（{@code HUMAN} / {@code AGENT}）
 * @param userId 真人用户 ID（Agent 为 {@code null}）
 * @param agentDefinitionId Agent 定义 ID（真人为 {@code null}）
 * @param displayName 团队内显示名
 * @param teamRole 团队角色
 * @param operatorUserId 操作人用户 ID
 * @param occurredAt 事件发生时间（UTC）
 */
public record TeamMemberAddedEvent(
    String eventId,
    String teamId,
    String projectId,
    String memberId,
    String memberType,
    String userId,
    String agentDefinitionId,
    String displayName,
    String teamRole,
    String operatorUserId,
    Instant occurredAt)
    implements DomainEvent {

  /** 事件类型常量。 */
  public static final String EVENT_TYPE = "org.team.member.added";

  /** 紧凑构造器：校验关键字段非空。 */
  public TeamMemberAddedEvent {
    Objects.requireNonNull(eventId, "eventId must not be null");
    Objects.requireNonNull(teamId, "teamId must not be null");
    Objects.requireNonNull(memberId, "memberId must not be null");
    Objects.requireNonNull(memberType, "memberType must not be null");
    Objects.requireNonNull(occurredAt, "occurredAt must not be null");
  }

  /**
   * 构造新的团队成员添加事件。
   *
   * @param teamId 团队 ID
   * @param projectId 项目 ID
   * @param memberId 新增成员 ID
   * @param memberType 成员类型
   * @param userId 真人用户 ID
   * @param agentDefinitionId Agent 定义 ID
   * @param displayName 团队内显示名
   * @param teamRole 团队角色
   * @param operatorUserId 操作人用户 ID
   * @return 领域事件实例
   */
  public static TeamMemberAddedEvent of(
      String teamId,
      String projectId,
      String memberId,
      String memberType,
      String userId,
      String agentDefinitionId,
      String displayName,
      String teamRole,
      String operatorUserId) {
    return new TeamMemberAddedEvent(
        IdGenerator.nextId(),
        teamId,
        projectId,
        memberId,
        memberType,
        userId,
        agentDefinitionId,
        displayName,
        teamRole,
        operatorUserId,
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

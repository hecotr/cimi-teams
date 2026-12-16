package com.cimi.teams.org.api;

import com.cimi.teams.platform.core.event.DomainEvent;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;
import java.util.Objects;

/**
 * 团队成员移除领域事件。
 *
 * <p>供 {@code im}（同步移出会话成员并强制 KICK）与 {@code session}（撤销 MCP 凭证与释放租约）监听。
 *
 * @param eventId 事件唯一 ID
 * @param teamId 团队 ID
 * @param projectId 所属项目 ID
 * @param memberId 被移除成员 ID
 * @param memberType 成员类型（{@code HUMAN} / {@code AGENT}）
 * @param userId 真人用户 ID（Agent 为 {@code null}）
 * @param agentDefinitionId Agent 定义 ID（真人为 {@code null}）
 * @param operatorUserId 操作人用户 ID
 * @param reason 移除原因
 * @param occurredAt 事件发生时间（UTC）
 */
public record TeamMemberRemovedEvent(
    String eventId,
    String teamId,
    String projectId,
    String memberId,
    String memberType,
    String userId,
    String agentDefinitionId,
    String operatorUserId,
    String reason,
    Instant occurredAt)
    implements DomainEvent {

  /** 事件类型常量。 */
  public static final String EVENT_TYPE = "org.team.member.removed";

  /** 紧凑构造器：校验关键字段非空。 */
  public TeamMemberRemovedEvent {
    Objects.requireNonNull(eventId, "eventId must not be null");
    Objects.requireNonNull(teamId, "teamId must not be null");
    Objects.requireNonNull(memberId, "memberId must not be null");
    Objects.requireNonNull(memberType, "memberType must not be null");
    Objects.requireNonNull(occurredAt, "occurredAt must not be null");
  }

  /**
   * 构造新的团队成员移除事件。
   *
   * @param teamId 团队 ID
   * @param projectId 项目 ID
   * @param memberId 被移除成员 ID
   * @param memberType 成员类型
   * @param userId 真人用户 ID
   * @param agentDefinitionId Agent 定义 ID
   * @param operatorUserId 操作人用户 ID
   * @param reason 移除原因
   * @return 领域事件实例
   */
  public static TeamMemberRemovedEvent of(
      String teamId,
      String projectId,
      String memberId,
      String memberType,
      String userId,
      String agentDefinitionId,
      String operatorUserId,
      String reason) {
    return new TeamMemberRemovedEvent(
        IdGenerator.nextId(),
        teamId,
        projectId,
        memberId,
        memberType,
        userId,
        agentDefinitionId,
        operatorUserId,
        reason,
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

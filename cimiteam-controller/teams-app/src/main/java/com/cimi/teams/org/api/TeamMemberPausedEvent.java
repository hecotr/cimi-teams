package com.cimi.teams.org.api;

import com.cimi.teams.platform.core.event.DomainEvent;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;
import java.util.Objects;

/**
 * 团队 Agent 成员暂停/恢复领域事件。
 *
 * <p>供 {@code mailbox} / {@code session}（暂停或恢复 Agent 激活派发与 MCP 凭证）与 {@code audit} 监听。
 *
 * @param eventId 事件唯一 ID
 * @param teamId 团队 ID
 * @param projectId 所属项目 ID
 * @param memberId 成员 ID
 * @param agentDefinitionId Agent 定义 ID
 * @param paused {@code true} 表示暂停，{@code false} 表示恢复活跃
 * @param operatorUserId 操作人用户 ID
 * @param reason 暂停/恢复原因
 * @param occurredAt 事件发生时间（UTC）
 */
public record TeamMemberPausedEvent(
    String eventId,
    String teamId,
    String projectId,
    String memberId,
    String agentDefinitionId,
    boolean paused,
    String operatorUserId,
    String reason,
    Instant occurredAt)
    implements DomainEvent {

  /** 事件类型常量。 */
  public static final String EVENT_TYPE = "org.team.member.paused";

  /** 紧凑构造器：校验关键字段非空。 */
  public TeamMemberPausedEvent {
    Objects.requireNonNull(eventId, "eventId must not be null");
    Objects.requireNonNull(teamId, "teamId must not be null");
    Objects.requireNonNull(memberId, "memberId must not be null");
    Objects.requireNonNull(occurredAt, "occurredAt must not be null");
  }

  /**
   * 构造新的成员暂停/恢复事件。
   *
   * @param teamId 团队 ID
   * @param projectId 项目 ID
   * @param memberId 成员 ID
   * @param agentDefinitionId Agent 定义 ID
   * @param paused 是否暂停
   * @param operatorUserId 操作人用户 ID
   * @param reason 原因说明
   * @return 领域事件实例
   */
  public static TeamMemberPausedEvent of(
      String teamId,
      String projectId,
      String memberId,
      String agentDefinitionId,
      boolean paused,
      String operatorUserId,
      String reason) {
    return new TeamMemberPausedEvent(
        IdGenerator.nextId(),
        teamId,
        projectId,
        memberId,
        agentDefinitionId,
        paused,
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

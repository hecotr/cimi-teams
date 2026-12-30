package com.cimi.teams.guard.api;

import com.cimi.teams.platform.core.event.DomainEvent;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;
import java.util.Objects;

/**
 * 防护规则触发拦截领域事件（AG-044 / R27）。
 *
 * @param eventId 领域事件唯一 ID
 * @param guardEventId 持久化防护记录 ID（{@code gd_guard_event.id}）
 * @param teamId 所属团队 ID
 * @param teamSessionId 所属协作会话 ID
 * @param taskId 关联任务 ID（可为空）
 * @param violationType 违规类型编码
 * @param action 防护动作（{@code BLOCK}/{@code WARN}）
 * @param reason 拦截原因
 * @param todoId 生成的 {@code GUARD_CONTINUE} 待办 ID（未生成时为 {@code null}）
 * @param occurredAt 事件发生时间（UTC）
 */
public record GuardViolatedEvent(
    String eventId,
    String guardEventId,
    String teamId,
    String teamSessionId,
    String taskId,
    String violationType,
    String action,
    String reason,
    String todoId,
    Instant occurredAt)
    implements DomainEvent {

  /** 领域事件类型常量。 */
  public static final String EVENT_TYPE = "guard.violated";

  /** 紧凑构造器：校验核心字段非空。 */
  public GuardViolatedEvent {
    Objects.requireNonNull(eventId, "eventId must not be null");
    Objects.requireNonNull(guardEventId, "guardEventId must not be null");
    Objects.requireNonNull(teamId, "teamId must not be null");
    Objects.requireNonNull(teamSessionId, "teamSessionId must not be null");
    Objects.requireNonNull(violationType, "violationType must not be null");
    Objects.requireNonNull(action, "action must not be null");
    Objects.requireNonNull(occurredAt, "occurredAt must not be null");
  }

  /**
   * 构造新的防护触发领域事件。
   *
   * @param guardEventId 防护记录 ID
   * @param teamId 团队 ID
   * @param teamSessionId 协作会话 ID
   * @param taskId 任务 ID
   * @param violationType 违规类型编码
   * @param action 防护动作
   * @param reason 原因
   * @param todoId 待办 ID
   * @return 领域事件实例
   */
  public static GuardViolatedEvent of(
      String guardEventId,
      String teamId,
      String teamSessionId,
      String taskId,
      String violationType,
      String action,
      String reason,
      String todoId) {
    return new GuardViolatedEvent(
        IdGenerator.nextId(),
        guardEventId,
        teamId,
        teamSessionId,
        taskId,
        violationType,
        action,
        reason,
        todoId,
        Instant.now());
  }

  @Override
  public String eventType() {
    return EVENT_TYPE;
  }

  @Override
  public String aggregateId() {
    return teamSessionId;
  }
}

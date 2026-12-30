package com.cimi.teams.approval.api;

import com.cimi.teams.platform.core.event.DomainEvent;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;
import java.util.Objects;

/**
 * 真人待办已作废领域事件（TD-007 / R21）。
 *
 * <p>当关联 Activation 进入终态（{@code ACTIVATION_ENDED}）、来源任务取消或验收产物版本被新轮次取代时发布，供前端卡片刷新与下游状态同步。
 *
 * @param eventId 事件唯一 ID
 * @param todoId 待办主键 ID
 * @param kind 待办类型
 * @param teamId 所属团队 ID
 * @param taskId 关联任务 ID
 * @param activationId 关联 Activation ID
 * @param targetType 目标对象类型
 * @param targetId 目标对象 ID
 * @param voidReason 作废原因
 * @param occurredAt 事件发生时间（UTC）
 */
public record TodoVoidedEvent(
    String eventId,
    String todoId,
    String kind,
    String teamId,
    String taskId,
    String activationId,
    String targetType,
    String targetId,
    String voidReason,
    Instant occurredAt)
    implements DomainEvent {

  /** 领域事件类型常量。 */
  public static final String EVENT_TYPE = "todo.voided";

  /** 紧凑构造器：校验关键字段非空。 */
  public TodoVoidedEvent {
    Objects.requireNonNull(eventId, "eventId must not be null");
    Objects.requireNonNull(todoId, "todoId must not be null");
    Objects.requireNonNull(kind, "kind must not be null");
    Objects.requireNonNull(voidReason, "voidReason must not be null");
    Objects.requireNonNull(occurredAt, "occurredAt must not be null");
  }

  /**
   * 构造新的待办作废领域事件。
   *
   * @param todoId 待办 ID
   * @param kind 待办类型
   * @param teamId 团队 ID
   * @param taskId 任务 ID
   * @param activationId Activation ID
   * @param targetType 目标对象类型
   * @param targetId 目标对象 ID
   * @param voidReason 作废原因
   * @return 领域事件实例
   */
  public static TodoVoidedEvent of(
      String todoId,
      String kind,
      String teamId,
      String taskId,
      String activationId,
      String targetType,
      String targetId,
      String voidReason) {
    return new TodoVoidedEvent(
        IdGenerator.nextId(),
        todoId,
        kind,
        teamId,
        taskId,
        activationId,
        targetType,
        targetId,
        voidReason,
        Instant.now());
  }

  @Override
  public String eventType() {
    return EVENT_TYPE;
  }

  @Override
  public String aggregateId() {
    return todoId;
  }
}

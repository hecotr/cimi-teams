package com.cimi.teams.approval.api;

import com.cimi.teams.platform.core.event.DomainEvent;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;
import java.util.Objects;

/**
 * 真人待办已决出领域事件（TD-003 / AG-065）。
 *
 * <p>供下游 {@code mailbox} / {@code ControlService} / {@code task} / {@code guard} 订阅，用于推送工具权限结果给
 * Worker、恢复 Guard 拦截循环或推进任务状态与返工。
 *
 * @param eventId 事件唯一 ID
 * @param todoId 待办主键 ID
 * @param kind 待办类型
 * @param teamId 所属团队 ID
 * @param taskId 关联任务 ID
 * @param activationId 关联 Activation ID
 * @param targetType 决定针对的对象类型
 * @param targetId 决定针对的对象 ID
 * @param decision 决定取值
 * @param comment 意见、驳回原因或答复内容
 * @param decidedBy 决定人用户 ID
 * @param decidedVia 处理入口
 * @param rememberInSession 是否在成员会话内记住规则
 * @param patternHint 规则匹配模式提示
 * @param occurredAt 事件发生时间（UTC）
 */
public record TodoDecidedEvent(
    String eventId,
    String todoId,
    String kind,
    String teamId,
    String taskId,
    String activationId,
    String targetType,
    String targetId,
    String decision,
    String comment,
    String decidedBy,
    String decidedVia,
    boolean rememberInSession,
    String patternHint,
    Instant occurredAt)
    implements DomainEvent {

  /** 领域事件类型常量。 */
  public static final String EVENT_TYPE = "todo.decided";

  /** 紧凑构造器：校验关键字段非空。 */
  public TodoDecidedEvent {
    Objects.requireNonNull(eventId, "eventId must not be null");
    Objects.requireNonNull(todoId, "todoId must not be null");
    Objects.requireNonNull(kind, "kind must not be null");
    Objects.requireNonNull(decision, "decision must not be null");
    Objects.requireNonNull(decidedBy, "decidedBy must not be null");
    Objects.requireNonNull(occurredAt, "occurredAt must not be null");
  }

  /**
   * 构造新的待办决定领域事件。
   *
   * @param todoId 待办 ID
   * @param kind 待办类型
   * @param teamId 团队 ID
   * @param taskId 任务 ID
   * @param activationId Activation ID
   * @param targetType 目标对象类型
   * @param targetId 目标对象 ID
   * @param decision 决定取值
   * @param comment 意见或答复内容
   * @param decidedBy 决定人用户 ID
   * @param decidedVia 处理入口
   * @param rememberInSession 是否记住会话规则
   * @param patternHint 模式提示
   * @return 领域事件实例
   */
  public static TodoDecidedEvent of(
      String todoId,
      String kind,
      String teamId,
      String taskId,
      String activationId,
      String targetType,
      String targetId,
      String decision,
      String comment,
      String decidedBy,
      String decidedVia,
      boolean rememberInSession,
      String patternHint) {
    return new TodoDecidedEvent(
        IdGenerator.nextId(),
        todoId,
        kind,
        teamId,
        taskId,
        activationId,
        targetType,
        targetId,
        decision,
        comment,
        decidedBy,
        decidedVia,
        rememberInSession,
        patternHint,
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

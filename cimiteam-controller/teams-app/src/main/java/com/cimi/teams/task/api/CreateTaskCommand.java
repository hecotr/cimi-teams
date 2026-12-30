package com.cimi.teams.task.api;

import java.time.LocalDateTime;

/**
 * 创建根任务命令（TK-001）。
 *
 * @param teamId 所属团队 ID
 * @param teamSessionId 所属协作会话 ID（可选）
 * @param title 任务标题
 * @param description 任务描述
 * @param completionCriteria 完成条件
 * @param businessOwnerMemberId 业务负责人成员 ID（可选，默认创建者）
 * @param assigneeMemberId 初始执行者成员 ID（可选）
 * @param acceptorMemberId 验收人成员 ID（可选）
 * @param acceptanceMode 验收方式（{@code SELF} / {@code MANUAL}，默认 {@code SELF}）
 * @param priority 优先级（{@code URGENT} / {@code HIGH} / {@code MEDIUM} / {@code LOW}，默认 {@code
 *     MEDIUM}）
 * @param dueAt 截止时间（可选）
 * @param autoStart 是否创建后自动启动为 {@code IN_PROGRESS}
 * @param operatorId 操作人 ID
 */
public record CreateTaskCommand(
    String teamId,
    String teamSessionId,
    String title,
    String description,
    String completionCriteria,
    String businessOwnerMemberId,
    String assigneeMemberId,
    String acceptorMemberId,
    String acceptanceMode,
    String priority,
    LocalDateTime dueAt,
    boolean autoStart,
    String operatorId,
    String participationMode) {
  public CreateTaskCommand(
      String teamId,
      String teamSessionId,
      String title,
      String description,
      String completionCriteria,
      String businessOwnerMemberId,
      String assigneeMemberId,
      String acceptorMemberId,
      String acceptanceMode,
      String priority,
      LocalDateTime dueAt,
      boolean autoStart,
      String operatorId) {
    this(
        teamId,
        teamSessionId,
        title,
        description,
        completionCriteria,
        businessOwnerMemberId,
        assigneeMemberId,
        acceptorMemberId,
        acceptanceMode,
        priority,
        dueAt,
        autoStart,
        operatorId,
        "COLLABORATE");
  }
}

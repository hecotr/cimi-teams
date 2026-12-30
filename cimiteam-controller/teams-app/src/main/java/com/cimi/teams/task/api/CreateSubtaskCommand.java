package com.cimi.teams.task.api;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 创建子任务命令（TK-003）。
 *
 * @param title 子任务标题
 * @param description 子任务描述
 * @param completionCriteria 完成条件
 * @param assigneeMemberId 初始执行者成员 ID（可选）
 * @param acceptorMemberId 验收人成员 ID（可选）
 * @param acceptanceMode 验收方式（{@code SELF} / {@code MANUAL}，默认 {@code SELF}）
 * @param priority 优先级（默认 {@code MEDIUM}）
 * @param dueAt 截止时间（可选）
 * @param dependsOn 前置依赖任务 ID 列表（可选）
 * @param operatorId 操作人 ID
 */
public record CreateSubtaskCommand(
    String title,
    String description,
    String completionCriteria,
    String assigneeMemberId,
    String acceptorMemberId,
    String acceptanceMode,
    String priority,
    LocalDateTime dueAt,
    List<String> dependsOn,
    String operatorId,
    String coordination) {
  public CreateSubtaskCommand(
      String title,
      String description,
      String completionCriteria,
      String assigneeMemberId,
      String acceptorMemberId,
      String acceptanceMode,
      String priority,
      LocalDateTime dueAt,
      List<String> dependsOn,
      String operatorId) {
    this(
        title,
        description,
        completionCriteria,
        assigneeMemberId,
        acceptorMemberId,
        acceptanceMode,
        priority,
        dueAt,
        dependsOn,
        operatorId,
        null);
  }
}

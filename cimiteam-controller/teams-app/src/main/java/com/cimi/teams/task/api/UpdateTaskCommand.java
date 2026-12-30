package com.cimi.teams.task.api;

import java.time.LocalDateTime;

/**
 * 编辑任务基本信息命令（TK-004）。
 *
 * @param title 新标题（可选）
 * @param description 新描述（可选）
 * @param completionCriteria 新完成条件（可选）
 * @param priority 新优先级（可选）
 * @param dueAt 新截止时间（可选）
 * @param expectedVersion 乐观锁期望版本号（可选）
 * @param operatorId 操作人 ID
 */
public record UpdateTaskCommand(
    String title,
    String description,
    String completionCriteria,
    String priority,
    LocalDateTime dueAt,
    Integer expectedVersion,
    String operatorId,
    String coordination) {
  public UpdateTaskCommand(
      String title,
      String description,
      String completionCriteria,
      String priority,
      LocalDateTime dueAt,
      Integer expectedVersion,
      String operatorId) {
    this(
        title, description, completionCriteria, priority, dueAt, expectedVersion, operatorId, null);
  }
}

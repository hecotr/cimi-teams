package com.cimi.teams.task.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;

/** 任务变更历史与活动记录持久化实体（映射 {@code tk_task_activity}）。 */
@TableName("tk_task_activity")
public class TaskActivityEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 任务 ID。 */
  @TableField("task_id")
  private String taskId;

  /** 所属根任务 ID。 */
  @TableField("root_id")
  private String rootId;

  /** 操作类型。 */
  @TableField("operation")
  private String operation;

  /** 字段级变更明细 JSON（{@code [{field, from, to}]}）。 */
  @TableField("changes")
  private String changesJson;

  /** 操作者 ID。 */
  @TableField("actor_id")
  private String actorId;

  /** 操作者类型（{@code USER} / {@code AGENT} / {@code SYSTEM}）。 */
  @TableField("actor_type")
  private String actorType;

  /** 操作来源（{@code WEB} / {@code MCP} / {@code RULE}）。 */
  @TableField("source")
  private String source;

  /** 关联 Activation ID（Agent 操作时）。 */
  @TableField("activation_id")
  private String activationId;

  public String getTaskId() {
    return taskId;
  }

  public void setTaskId(String taskId) {
    this.taskId = taskId;
  }

  public String getRootId() {
    return rootId;
  }

  public void setRootId(String rootId) {
    this.rootId = rootId;
  }

  public String getOperation() {
    return operation;
  }

  public void setOperation(String operation) {
    this.operation = operation;
  }

  public String getChangesJson() {
    return changesJson;
  }

  public void setChangesJson(String changesJson) {
    this.changesJson = changesJson;
  }

  public String getActorId() {
    return actorId;
  }

  public void setActorId(String actorId) {
    this.actorId = actorId;
  }

  public String getActorType() {
    return actorType;
  }

  public void setActorType(String actorType) {
    this.actorType = actorType;
  }

  public String getSource() {
    return source;
  }

  public void setSource(String source) {
    this.source = source;
  }

  public String getActivationId() {
    return activationId;
  }

  public void setActivationId(String activationId) {
    this.activationId = activationId;
  }
}

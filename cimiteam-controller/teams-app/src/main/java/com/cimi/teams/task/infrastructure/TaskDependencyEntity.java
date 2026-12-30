package com.cimi.teams.task.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;

/** 任务 DAG 依赖边持久化实体（映射 {@code tk_task_dependency}）。 */
@TableName("tk_task_dependency")
public class TaskDependencyEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 所属根任务 ID（同任务图内建依赖）。 */
  @TableField("root_id")
  private String rootId;

  /** 前置任务 ID。 */
  @TableField("upstream_task_id")
  private String upstreamTaskId;

  /** 后置任务 ID。 */
  @TableField("downstream_task_id")
  private String downstreamTaskId;

  public String getRootId() {
    return rootId;
  }

  public void setRootId(String rootId) {
    this.rootId = rootId;
  }

  public String getUpstreamTaskId() {
    return upstreamTaskId;
  }

  public void setUpstreamTaskId(String upstreamTaskId) {
    this.upstreamTaskId = upstreamTaskId;
  }

  public String getDownstreamTaskId() {
    return downstreamTaskId;
  }

  public void setDownstreamTaskId(String downstreamTaskId) {
    this.downstreamTaskId = downstreamTaskId;
  }
}

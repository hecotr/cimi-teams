package com.cimi.teams.workspace.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/** Workspace 持久化实体，映射 {@code ws_workspace} 表（{@code phase1-db-schema.md §13.2}）。 */
@TableName("ws_workspace")
public class WorkspaceEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** Workspace 类型（{@code TEAM} / {@code TASK}）。 */
  @TableField("type")
  private String type;

  /** 所属团队 ID。 */
  @TableField("team_id")
  private String teamId;

  /** 所属根任务 ID（{@code TASK} 类型必填）。 */
  @TableField("task_id")
  private String taskId;

  /** 共享文件系统中的相对根路径。 */
  @TableField("root_path")
  private String rootPath;

  /** 状态（{@code ACTIVE} / {@code ARCHIVED}）。 */
  @TableField("status")
  private String status;

  /** 归档时间（北京时间）。 */
  @TableField("archived_at")
  private LocalDateTime archivedAt;

  public String getType() {
    return type;
  }

  public void setType(String type) {
    this.type = type;
  }

  public String getTeamId() {
    return teamId;
  }

  public void setTeamId(String teamId) {
    this.teamId = teamId;
  }

  public String getTaskId() {
    return taskId;
  }

  public void setTaskId(String taskId) {
    this.taskId = taskId;
  }

  public String getRootPath() {
    return rootPath;
  }

  public void setRootPath(String rootPath) {
    this.rootPath = rootPath;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public LocalDateTime getArchivedAt() {
    return archivedAt;
  }

  public void setArchivedAt(LocalDateTime archivedAt) {
    this.archivedAt = archivedAt;
  }
}

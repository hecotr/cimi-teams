package com.cimi.teams.workspace.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.cimi.teams.platform.data.entity.BaseEntity;

/** 产物持久化实体，映射 {@code ws_artifact} 表（{@code phase1-db-schema.md §13.5}）。 */
@TableName("ws_artifact")
public class ArtifactEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 所属团队 ID。 */
  @TableField("team_id")
  private String teamId;

  /** 所属任务 ID（可为子任务）。 */
  @TableField("task_id")
  private String taskId;

  /** 所属根任务 ID。 */
  @TableField("root_task_id")
  private String rootTaskId;

  /** 产物名称。 */
  @TableField("name")
  private String name;

  /** 产物描述。 */
  @TableField("description")
  private String description;

  /** 可见范围（{@code TASK_MEMBERS} / {@code TEAM}）。 */
  @TableField("visibility")
  private String visibility;

  /** 最新版本号（从 1 递增）。 */
  @TableField("latest_version_no")
  private Integer latestVersionNo;

  /** 创建者成员 ID。 */
  @TableField("created_by_member_id")
  private String createdByMemberId;

  /** 乐观锁版本号。 */
  @Version
  @TableField("version")
  private Integer version;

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

  public String getRootTaskId() {
    return rootTaskId;
  }

  public void setRootTaskId(String rootTaskId) {
    this.rootTaskId = rootTaskId;
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }

  public String getDescription() {
    return description;
  }

  public void setDescription(String description) {
    this.description = description;
  }

  public String getVisibility() {
    return visibility;
  }

  public void setVisibility(String visibility) {
    this.visibility = visibility;
  }

  public Integer getLatestVersionNo() {
    return latestVersionNo;
  }

  public void setLatestVersionNo(Integer latestVersionNo) {
    this.latestVersionNo = latestVersionNo;
  }

  public String getCreatedByMemberId() {
    return createdByMemberId;
  }

  public void setCreatedByMemberId(String createdByMemberId) {
    this.createdByMemberId = createdByMemberId;
  }

  public Integer getVersion() {
    return version;
  }

  public void setVersion(Integer version) {
    this.version = version;
  }
}

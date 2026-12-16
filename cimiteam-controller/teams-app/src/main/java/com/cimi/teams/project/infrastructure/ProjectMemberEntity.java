package com.cimi.teams.project.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/** 项目成员持久化实体，映射 {@code prj_project_member} 表（{@code phase1-db-schema.md §3.2}）。 */
@TableName("prj_project_member")
public class ProjectMemberEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 所属项目 ID。 */
  @TableField("project_id")
  private String projectId;

  /** 用户 ID。 */
  @TableField("user_id")
  private String userId;

  /** 项目成员角色（{@code OWNER} / {@code ADMIN} / {@code MEMBER}）。 */
  @TableField("role")
  private String role;

  @TableField("pack_managed")
  private Boolean packManaged;

  public Boolean getPackManaged() {
    return packManaged;
  }

  public void setPackManaged(Boolean managed) {
    this.packManaged = managed;
  }

  /** 加入时间（北京时间）。 */
  @TableField("joined_at")
  private LocalDateTime joinedAt;

  /**
   * 获取所属项目 ID。
   *
   * @return 项目 ID
   */
  public String getProjectId() {
    return projectId;
  }

  /**
   * 设置所属项目 ID。
   *
   * @param projectId 项目 ID
   */
  public void setProjectId(String projectId) {
    this.projectId = projectId;
  }

  /**
   * 获取用户 ID。
   *
   * @return 用户 ID
   */
  public String getUserId() {
    return userId;
  }

  /**
   * 设置用户 ID。
   *
   * @param userId 用户 ID
   */
  public void setUserId(String userId) {
    this.userId = userId;
  }

  /**
   * 获取项目成员角色。
   *
   * @return 角色编码
   */
  public String getRole() {
    return role;
  }

  /**
   * 设置项目成员角色。
   *
   * @param role 角色编码
   */
  public void setRole(String role) {
    this.role = role;
  }

  /**
   * 获取加入时间。
   *
   * @return 加入时间
   */
  public LocalDateTime getJoinedAt() {
    return joinedAt;
  }

  /**
   * 设置加入时间。
   *
   * @param joinedAt 加入时间
   */
  public void setJoinedAt(LocalDateTime joinedAt) {
    this.joinedAt = joinedAt;
  }
}

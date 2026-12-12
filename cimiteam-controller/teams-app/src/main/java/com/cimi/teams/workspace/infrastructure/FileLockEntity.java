package com.cimi.teams.workspace.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/** 文件锁持久化实体，映射 {@code ws_file_lock} 表（{@code phase1-db-schema.md §13.4}）。 */
@TableName("ws_file_lock")
public class FileLockEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 所属 Workspace ID。 */
  @TableField("workspace_id")
  private String workspaceId;

  /** 被锁定的规范化相对路径。 */
  @TableField("rel_path")
  private String relPath;

  /** 持有者成员 ID。 */
  @TableField("holder_member_id")
  private String holderMemberId;

  /** 关联的 Activation ID（可选）。 */
  @TableField("activation_id")
  private String activationId;

  /** 单调递增的 fencing token。 */
  @TableField("fencing_token")
  private Long fencingToken;

  /** 租约到期时间（北京时间）。 */
  @TableField("expires_at")
  private LocalDateTime expiresAt;

  /** 状态（{@code HELD} / {@code RELEASED} / {@code EXPIRED} / {@code FORCE_RELEASED}）。 */
  @TableField("status")
  private String status;

  /** 释放时间（北京时间）。 */
  @TableField("released_at")
  private LocalDateTime releasedAt;

  /** 释放人 ID（强制释放时记录管理员 ID）。 */
  @TableField("released_by")
  private String releasedBy;

  public String getWorkspaceId() {
    return workspaceId;
  }

  public void setWorkspaceId(String workspaceId) {
    this.workspaceId = workspaceId;
  }

  public String getRelPath() {
    return relPath;
  }

  public void setRelPath(String relPath) {
    this.relPath = relPath;
  }

  public String getHolderMemberId() {
    return holderMemberId;
  }

  public void setHolderMemberId(String holderMemberId) {
    this.holderMemberId = holderMemberId;
  }

  public String getActivationId() {
    return activationId;
  }

  public void setActivationId(String activationId) {
    this.activationId = activationId;
  }

  public Long getFencingToken() {
    return fencingToken;
  }

  public void setFencingToken(Long fencingToken) {
    this.fencingToken = fencingToken;
  }

  public LocalDateTime getExpiresAt() {
    return expiresAt;
  }

  public void setExpiresAt(LocalDateTime expiresAt) {
    this.expiresAt = expiresAt;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public LocalDateTime getReleasedAt() {
    return releasedAt;
  }

  public void setReleasedAt(LocalDateTime releasedAt) {
    this.releasedAt = releasedAt;
  }

  public String getReleasedBy() {
    return releasedBy;
  }

  public void setReleasedBy(String releasedBy) {
    this.releasedBy = releasedBy;
  }
}

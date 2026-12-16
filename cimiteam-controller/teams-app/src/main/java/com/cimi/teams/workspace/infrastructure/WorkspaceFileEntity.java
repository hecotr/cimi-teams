package com.cimi.teams.workspace.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;

/** 文件元数据持久化实体，映射 {@code ws_file} 表（{@code phase1-db-schema.md §13.1 / §13.2}）。 */
@TableName("ws_file")
public class WorkspaceFileEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 所属 Workspace ID（独立消息附件可为空）。 */
  @TableField("workspace_id")
  private String workspaceId;

  /** Workspace 内规范化相对路径。 */
  @TableField("rel_path")
  private String relPath;

  /** 是否为目录。 */
  @TableField("is_dir")
  private Boolean isDir;

  /** 外部文件管理服务中的文件引用 ID。 */
  @TableField("file_service_id")
  private String fileServiceId;

  /** 文件或目录名。 */
  @TableField("name")
  private String name;

  /** 文件大小（字节）。 */
  @TableField("size_bytes")
  private Long sizeBytes;

  /** MIME 类型。 */
  @TableField("mime_type")
  private String mimeType;

  /** 内容 SHA-256 哈希。 */
  @TableField("sha256")
  private String sha256;

  /** 权限归属范围类型（{@code MESSAGE} / {@code TEAM} / {@code TASK}）。 */
  @TableField("scope_type")
  private String scopeType;

  /** 权限归属范围 ID。 */
  @TableField("scope_id")
  private String scopeId;

  /** 状态（{@code UPLOADING} / {@code READY} / {@code FAILED}）。 */
  @TableField("status")
  private String status;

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

  public Boolean getIsDir() {
    return isDir;
  }

  public void setIsDir(Boolean isDir) {
    this.isDir = isDir;
  }

  public String getFileServiceId() {
    return fileServiceId;
  }

  public void setFileServiceId(String fileServiceId) {
    this.fileServiceId = fileServiceId;
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }

  public Long getSizeBytes() {
    return sizeBytes;
  }

  public void setSizeBytes(Long sizeBytes) {
    this.sizeBytes = sizeBytes;
  }

  public String getMimeType() {
    return mimeType;
  }

  public void setMimeType(String mimeType) {
    this.mimeType = mimeType;
  }

  public String getSha256() {
    return sha256;
  }

  public void setSha256(String sha256) {
    this.sha256 = sha256;
  }

  public String getScopeType() {
    return scopeType;
  }

  public void setScopeType(String scopeType) {
    this.scopeType = scopeType;
  }

  public String getScopeId() {
    return scopeId;
  }

  public void setScopeId(String scopeId) {
    this.scopeId = scopeId;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }
}

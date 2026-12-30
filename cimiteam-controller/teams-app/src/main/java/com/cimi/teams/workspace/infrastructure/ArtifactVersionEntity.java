package com.cimi.teams.workspace.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;

/** 产物版本持久化实体，映射 {@code ws_artifact_version} 表（{@code phase1-db-schema.md §13.6}）。 */
@TableName("ws_artifact_version")
public class ArtifactVersionEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 所属产物 ID。 */
  @TableField("artifact_id")
  private String artifactId;

  /** 递增版本号（从 1 开始）。 */
  @TableField("version_no")
  private Integer versionNo;

  /** 来源 Workspace 相对路径。 */
  @TableField("source_path")
  private String sourcePath;

  /** 外部文件管理服务文件引用 ID。 */
  @TableField("file_service_id")
  private String fileServiceId;

  /** 内容 SHA-256 哈希。 */
  @TableField("content_hash")
  private String contentHash;

  /** 文件大小（字节）。 */
  @TableField("size_bytes")
  private Long sizeBytes;

  /** MIME 类型。 */
  @TableField("mime_type")
  private String mimeType;

  /** 版本说明。 */
  @TableField("note")
  private String note;

  /** 验收状态（{@code PUBLISHED} / {@code ACCEPTED} / {@code REJECTED}）。 */
  @TableField("status")
  private String status;

  /** 发布者成员 ID。 */
  @TableField("published_by_member_id")
  private String publishedByMemberId;

  /** 发布时关联的 Activation ID（可选）。 */
  @TableField("activation_id")
  private String activationId;

  /** 发布幂等键（可选）。 */
  @TableField("idempotency_key")
  private String idempotencyKey;

  public String getArtifactId() {
    return artifactId;
  }

  public void setArtifactId(String artifactId) {
    this.artifactId = artifactId;
  }

  public Integer getVersionNo() {
    return versionNo;
  }

  public void setVersionNo(Integer versionNo) {
    this.versionNo = versionNo;
  }

  public String getSourcePath() {
    return sourcePath;
  }

  public void setSourcePath(String sourcePath) {
    this.sourcePath = sourcePath;
  }

  public String getFileServiceId() {
    return fileServiceId;
  }

  public void setFileServiceId(String fileServiceId) {
    this.fileServiceId = fileServiceId;
  }

  public String getContentHash() {
    return contentHash;
  }

  public void setContentHash(String contentHash) {
    this.contentHash = contentHash;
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

  public String getNote() {
    return note;
  }

  public void setNote(String note) {
    this.note = note;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public String getPublishedByMemberId() {
    return publishedByMemberId;
  }

  public void setPublishedByMemberId(String publishedByMemberId) {
    this.publishedByMemberId = publishedByMemberId;
  }

  public String getActivationId() {
    return activationId;
  }

  public void setActivationId(String activationId) {
    this.activationId = activationId;
  }

  public String getIdempotencyKey() {
    return idempotencyKey;
  }

  public void setIdempotencyKey(String idempotencyKey) {
    this.idempotencyKey = idempotencyKey;
  }
}

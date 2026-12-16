package com.cimi.teams.approval.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/**
 * 人工验收记录持久化实体，映射 {@code ap_acceptance_record} 表（TD-030 / TD-033 ~ TD-037）。
 *
 * <p>严格绑定 {@code artifact_version_id} 与 {@code artifact_version_ids}，通过 {@code (task_id,
 * input_hash, purpose, round)} 唯一约束保障版本隔离与可追溯历史。
 */
@TableName("ap_acceptance_record")
public class AcceptanceRecordEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 所属团队 ID。 */
  @TableField("team_id")
  private String teamId;

  /** 所属任务 ID。 */
  @TableField("task_id")
  private String taskId;

  /** 返工轮次（从 1 递增）。 */
  @TableField("round")
  private Integer round;

  /** 验收目的（一期默认 {@code DELIVERY}）。 */
  @TableField("purpose")
  private String purpose;

  /** 验收方式（{@code SELF} / {@code MANUAL}）。 */
  @TableField("method")
  private String method;

  /** 绑定的主产物版本 ID。 */
  @TableField("artifact_version_id")
  private String artifactVersionId;

  /** 绑定的全部产物版本 ID 列表 JSON（对应 PostgreSQL {@code jsonb}）。 */
  @TableField("artifact_version_ids")
  private String artifactVersionIds;

  /** 产物版本列表 SHA-256 哈希。 */
  @TableField("input_hash")
  private String inputHash;

  /** 提交者成员 ID。 */
  @TableField("submitted_by_member_id")
  private String submittedByMemberId;

  /** 提交说明。 */
  @TableField("submit_note")
  private String submitNote;

  /** 验收状态（{@code PENDING}/{@code PASSED}/{@code REJECTED}/{@code SUPERSEDED}）。 */
  @TableField("status")
  private String status;

  /** 驳回原因或验收说明。 */
  @TableField("reason")
  private String reason;

  /** 驳回返工目标说明。 */
  @TableField("rework_target")
  private String reworkTarget;

  /** 验收决定人用户 ID。 */
  @TableField("decided_by")
  private String decidedBy;

  /** 验收决定时间（北京时间）。 */
  @TableField("decided_at")
  private LocalDateTime decidedAt;

  /** 关联的人工验收待办 ID。 */
  @TableField("todo_id")
  private String todoId;

  /** 乐观锁版本号。 */
  @Version
  @TableField("version")
  private Integer version;

  /**
   * 获取所属团队 ID。
   *
   * @return 团队 ID
   */
  public String getTeamId() {
    return teamId;
  }

  /**
   * 设置所属团队 ID。
   *
   * @param teamId 团队 ID
   */
  public void setTeamId(String teamId) {
    this.teamId = teamId;
  }

  /**
   * 获取所属任务 ID。
   *
   * @return 任务 ID
   */
  public String getTaskId() {
    return taskId;
  }

  /**
   * 设置所属任务 ID。
   *
   * @param taskId 任务 ID
   */
  public void setTaskId(String taskId) {
    this.taskId = taskId;
  }

  /**
   * 获取返工轮次。
   *
   * @return 轮次
   */
  public Integer getRound() {
    return round;
  }

  /**
   * 设置返工轮次。
   *
   * @param round 轮次
   */
  public void setRound(Integer round) {
    this.round = round;
  }

  /**
   * 获取验收目的。
   *
   * @return 验收目的
   */
  public String getPurpose() {
    return purpose;
  }

  /**
   * 设置验收目的。
   *
   * @param purpose 验收目的
   */
  public void setPurpose(String purpose) {
    this.purpose = purpose;
  }

  /**
   * 获取验收方式。
   *
   * @return 验收方式
   */
  public String getMethod() {
    return method;
  }

  /**
   * 设置验收方式。
   *
   * @param method 验收方式
   */
  public void setMethod(String method) {
    this.method = method;
  }

  /**
   * 获取绑定的主产物版本 ID。
   *
   * @return 主产物版本 ID
   */
  public String getArtifactVersionId() {
    return artifactVersionId;
  }

  /**
   * 设置绑定的主产物版本 ID。
   *
   * @param artifactVersionId 主产物版本 ID
   */
  public void setArtifactVersionId(String artifactVersionId) {
    this.artifactVersionId = artifactVersionId;
  }

  /**
   * 获取绑定的产物版本 ID 列表 JSON。
   *
   * @return 产物版本列表 JSON
   */
  public String getArtifactVersionIds() {
    return artifactVersionIds;
  }

  /**
   * 设置绑定的产物版本 ID 列表 JSON。
   *
   * @param artifactVersionIds 产物版本列表 JSON
   */
  public void setArtifactVersionIds(String artifactVersionIds) {
    this.artifactVersionIds = artifactVersionIds;
  }

  /**
   * 获取输入版本哈希。
   *
   * @return 输入哈希
   */
  public String getInputHash() {
    return inputHash;
  }

  /**
   * 设置输入版本哈希。
   *
   * @param inputHash 输入哈希
   */
  public void setInputHash(String inputHash) {
    this.inputHash = inputHash;
  }

  /**
   * 获取提交者成员 ID。
   *
   * @return 提交者成员 ID
   */
  public String getSubmittedByMemberId() {
    return submittedByMemberId;
  }

  /**
   * 设置提交者成员 ID。
   *
   * @param submittedByMemberId 提交者成员 ID
   */
  public void setSubmittedByMemberId(String submittedByMemberId) {
    this.submittedByMemberId = submittedByMemberId;
  }

  /**
   * 获取提交说明。
   *
   * @return 提交说明
   */
  public String getSubmitNote() {
    return submitNote;
  }

  /**
   * 设置提交说明。
   *
   * @param submitNote 提交说明
   */
  public void setSubmitNote(String submitNote) {
    this.submitNote = submitNote;
  }

  /**
   * 获取验收状态。
   *
   * @return 验收状态
   */
  public String getStatus() {
    return status;
  }

  /**
   * 设置验收状态。
   *
   * @param status 验收状态
   */
  public void setStatus(String status) {
    this.status = status;
  }

  /**
   * 获取驳回原因或验收说明。
   *
   * @return 驳回原因
   */
  public String getReason() {
    return reason;
  }

  /**
   * 设置驳回原因或验收说明。
   *
   * @param reason 驳回原因
   */
  public void setReason(String reason) {
    this.reason = reason;
  }

  /**
   * 获取返工目标说明。
   *
   * @return 返工目标
   */
  public String getReworkTarget() {
    return reworkTarget;
  }

  /**
   * 设置返工目标说明。
   *
   * @param reworkTarget 返工目标
   */
  public void setReworkTarget(String reworkTarget) {
    this.reworkTarget = reworkTarget;
  }

  /**
   * 获取验收决定人用户 ID。
   *
   * @return 决定人用户 ID
   */
  public String getDecidedBy() {
    return decidedBy;
  }

  /**
   * 设置验收决定人用户 ID。
   *
   * @param decidedBy 决定人用户 ID
   */
  public void setDecidedBy(String decidedBy) {
    this.decidedBy = decidedBy;
  }

  /**
   * 获取验收决定时间。
   *
   * @return 决定时间
   */
  public LocalDateTime getDecidedAt() {
    return decidedAt;
  }

  /**
   * 设置验收决定时间。
   *
   * @param decidedAt 决定时间
   */
  public void setDecidedAt(LocalDateTime decidedAt) {
    this.decidedAt = decidedAt;
  }

  /**
   * 获取关联人工验收待办 ID。
   *
   * @return 待办 ID
   */
  public String getTodoId() {
    return todoId;
  }

  /**
   * 设置关联人工验收待办 ID。
   *
   * @param todoId 待办 ID
   */
  public void setTodoId(String todoId) {
    this.todoId = todoId;
  }

  /**
   * 获取乐观锁版本号。
   *
   * @return 版本号
   */
  public Integer getVersion() {
    return version;
  }

  /**
   * 设置乐观锁版本号。
   *
   * @param version 版本号
   */
  public void setVersion(Integer version) {
    this.version = version;
  }
}

package com.cimi.teams.mailbox.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/** Agent 待办持久化实体（映射 {@code mb_mailbox_item}）。 */
@TableName("mb_mailbox_item")
public class MailboxItemEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 所属成员会话 ID。 */
  @TableField("member_session_id")
  private String memberSessionId;

  /** 目标 Agent 团队成员 ID。 */
  @TableField("team_member_id")
  private String teamMemberId;

  /** 所属协作会话 ID。 */
  @TableField("team_session_id")
  private String teamSessionId;

  /** 触发类型。 */
  @TableField("trigger_type")
  private String triggerType;

  /** 触发引用类型（MESSAGE / TASK / TODO）。 */
  @TableField("trigger_ref_type")
  private String triggerRefType;

  /** 触发引用 ID。 */
  @TableField("trigger_ref_id")
  private String triggerRefId;

  /** 关联任务 ID。 */
  @TableField("task_id")
  private String taskId;

  /** 优先级（0 最高）。 */
  @TableField("priority")
  private Integer priority;

  /** 全局唯一去重键。 */
  @TableField("dedup_key")
  private String dedupKey;

  /** 是否可与同任务其他待办合并。 */
  @TableField("mergeable")
  private Boolean mergeable;

  /** 因果链路 ID。 */
  @TableField("causation_id")
  private String causationId;

  /** 链路深度（R25）。 */
  @TableField("chain_depth")
  private Integer chainDepth;

  /** 待办状态（READY / CLAIMED / DONE / SKIPPED / CANCELLED / FAILED）。 */
  @TableField("status")
  private String status;

  /** 处理该待办的 Activation ID。 */
  @TableField("activation_id")
  private String activationId;

  /** 已尝试次数。 */
  @TableField("attempt")
  private Integer attempt;

  /** 可领取时间（支持防抖窗口与退避重试）。 */
  @TableField("available_at")
  private LocalDateTime availableAt;

  /** 处理结果说明。 */
  @TableField("result_note")
  private String resultNote;

  /** 乐观锁版本号。 */
  @Version
  @TableField("version")
  private Integer version;

  public String getMemberSessionId() {
    return memberSessionId;
  }

  public void setMemberSessionId(String memberSessionId) {
    this.memberSessionId = memberSessionId;
  }

  public String getTeamMemberId() {
    return teamMemberId;
  }

  public void setTeamMemberId(String teamMemberId) {
    this.teamMemberId = teamMemberId;
  }

  public String getTeamSessionId() {
    return teamSessionId;
  }

  public void setTeamSessionId(String teamSessionId) {
    this.teamSessionId = teamSessionId;
  }

  public String getTriggerType() {
    return triggerType;
  }

  public void setTriggerType(String triggerType) {
    this.triggerType = triggerType;
  }

  public String getTriggerRefType() {
    return triggerRefType;
  }

  public void setTriggerRefType(String triggerRefType) {
    this.triggerRefType = triggerRefType;
  }

  public String getTriggerRefId() {
    return triggerRefId;
  }

  public void setTriggerRefId(String triggerRefId) {
    this.triggerRefId = triggerRefId;
  }

  public String getTaskId() {
    return taskId;
  }

  public void setTaskId(String taskId) {
    this.taskId = taskId;
  }

  public Integer getPriority() {
    return priority;
  }

  public void setPriority(Integer priority) {
    this.priority = priority;
  }

  public String getDedupKey() {
    return dedupKey;
  }

  public void setDedupKey(String dedupKey) {
    this.dedupKey = dedupKey;
  }

  public Boolean getMergeable() {
    return mergeable;
  }

  public void setMergeable(Boolean mergeable) {
    this.mergeable = mergeable;
  }

  public String getCausationId() {
    return causationId;
  }

  public void setCausationId(String causationId) {
    this.causationId = causationId;
  }

  public Integer getChainDepth() {
    return chainDepth;
  }

  public void setChainDepth(Integer chainDepth) {
    this.chainDepth = chainDepth;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public String getActivationId() {
    return activationId;
  }

  public void setActivationId(String activationId) {
    this.activationId = activationId;
  }

  public Integer getAttempt() {
    return attempt;
  }

  public void setAttempt(Integer attempt) {
    this.attempt = attempt;
  }

  public LocalDateTime getAvailableAt() {
    return availableAt;
  }

  public void setAvailableAt(LocalDateTime availableAt) {
    this.availableAt = availableAt;
  }

  public String getResultNote() {
    return resultNote;
  }

  public void setResultNote(String resultNote) {
    this.resultNote = resultNote;
  }

  public Integer getVersion() {
    return version;
  }

  public void setVersion(Integer version) {
    this.version = version;
  }
}

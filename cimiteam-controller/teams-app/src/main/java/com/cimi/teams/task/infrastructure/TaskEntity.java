package com.cimi.teams.task.infrastructure;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/** 任务持久化实体（映射 {@code tk_task}，根任务与子任务共用）。 */
@TableName("tk_task")
public class TaskEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  @TableField("coordination")
  private String coordination;

  public String getCoordination() {
    return coordination;
  }

  public void setCoordination(String value) {
    coordination = value;
  }

  @TableField(value = "participation_mode", updateStrategy = FieldStrategy.NEVER)
  private String participationMode;

  public String getParticipationMode() {
    return participationMode;
  }

  public void setParticipationMode(String value) {
    participationMode = value;
  }

  @TableField(value = "workflow_version_id", updateStrategy = FieldStrategy.NEVER)
  private String workflowVersionId;

  public String getWorkflowVersionId() {
    return workflowVersionId;
  }

  public void setWorkflowVersionId(String id) {
    workflowVersionId = id;
  }

  /** 所属团队 ID。 */
  @TableField("team_id")
  private String teamId;

  /** 所属协作会话 ID。 */
  @TableField("team_session_id")
  private String teamSessionId;

  /** 根任务 ID（根任务为自身 ID）。 */
  @TableField("root_id")
  private String rootId;

  /** 父任务 ID（根任务为空）。 */
  @TableField("parent_id")
  private String parentId;

  /** 层级深度（根任务为 0）。 */
  @TableField("depth")
  private Integer depth;

  /** 任务标题。 */
  @TableField("title")
  private String title;

  /** 任务描述。 */
  @TableField("description")
  private String description;

  /** 完成条件。 */
  @TableField("completion_criteria")
  private String completionCriteria;

  /** 当前任务状态。 */
  @TableField("status")
  private String status;

  /** 暂停前状态（用于恢复时还原上下文）。 */
  @TableField(value = "status_before_pause", updateStrategy = FieldStrategy.ALWAYS)
  private String statusBeforePause;

  /** 是否处于暂停状态。 */
  @TableField("paused")
  private Boolean paused;

  /** 暂停时间。 */
  @TableField(value = "paused_at", updateStrategy = FieldStrategy.ALWAYS)
  private LocalDateTime pausedAt;

  /** 暂停原因。 */
  @TableField(value = "paused_reason", updateStrategy = FieldStrategy.ALWAYS)
  private String pausedReason;

  /** 阻塞原因。 */
  @TableField(value = "blocked_reason", updateStrategy = FieldStrategy.ALWAYS)
  private String blockedReason;

  /** 取消或失败原因。 */
  @TableField("cancel_reason")
  private String cancelReason;

  /** 优先级。 */
  @TableField("priority")
  private String priority;

  /** 创建者成员 ID。 */
  @TableField("creator_member_id")
  private String creatorMemberId;

  /** 业务负责人成员 ID。 */
  @TableField("business_owner_member_id")
  private String businessOwnerMemberId;

  /** 当前执行者成员 ID（认领走原子 CAS 更新）。 */
  @TableField(value = "assignee_member_id", updateStrategy = FieldStrategy.ALWAYS)
  private String assigneeMemberId;

  /** 验收人成员 ID。 */
  @TableField("acceptor_member_id")
  private String acceptorMemberId;

  /** 验收方式（{@code SELF} / {@code MANUAL}）。 */
  @TableField("acceptance_mode")
  private String acceptanceMode;

  /** 截止时间。 */
  @TableField("due_at")
  private LocalDateTime dueAt;

  /** 启动时间。 */
  @TableField("started_at")
  private LocalDateTime startedAt;

  /** 进入终态时间。 */
  @TableField("completed_at")
  private LocalDateTime completedAt;

  /** 当前返工轮次。 */
  @TableField("current_round")
  private Integer currentRound;

  /** 关联任务会话 ID（{@code TASK_THREAD}）。 */
  @TableField("conversation_id")
  private String conversationId;

  /** 关联任务工作空间 ID（{@code Task Workspace}）。 */
  @TableField("workspace_id")
  private String workspaceId;

  /** 消息转任务时的源会话 ID。 */
  @TableField("source_conversation_id")
  private String sourceConversationId;

  /** 消息转任务时的源消息 ID 列表 JSON。 */
  @TableField("source_message_ids")
  private String sourceMessageIdsJson;

  /** 是否已归档。 */
  @TableField("archived")
  private Boolean archived;

  /** 归档时间。 */
  @TableField("archived_at")
  private LocalDateTime archivedAt;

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

  public String getTeamSessionId() {
    return teamSessionId;
  }

  public void setTeamSessionId(String teamSessionId) {
    this.teamSessionId = teamSessionId;
  }

  public String getRootId() {
    return rootId;
  }

  public void setRootId(String rootId) {
    this.rootId = rootId;
  }

  public String getParentId() {
    return parentId;
  }

  public void setParentId(String parentId) {
    this.parentId = parentId;
  }

  public Integer getDepth() {
    return depth;
  }

  public void setDepth(Integer depth) {
    this.depth = depth;
  }

  public String getTitle() {
    return title;
  }

  public void setTitle(String title) {
    this.title = title;
  }

  public String getDescription() {
    return description;
  }

  public void setDescription(String description) {
    this.description = description;
  }

  public String getCompletionCriteria() {
    return completionCriteria;
  }

  public void setCompletionCriteria(String completionCriteria) {
    this.completionCriteria = completionCriteria;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public String getStatusBeforePause() {
    return statusBeforePause;
  }

  public void setStatusBeforePause(String statusBeforePause) {
    this.statusBeforePause = statusBeforePause;
  }

  public Boolean getPaused() {
    return paused;
  }

  public void setPaused(Boolean paused) {
    this.paused = paused;
  }

  public LocalDateTime getPausedAt() {
    return pausedAt;
  }

  public void setPausedAt(LocalDateTime pausedAt) {
    this.pausedAt = pausedAt;
  }

  public String getPausedReason() {
    return pausedReason;
  }

  public void setPausedReason(String pausedReason) {
    this.pausedReason = pausedReason;
  }

  public String getBlockedReason() {
    return blockedReason;
  }

  public void setBlockedReason(String blockedReason) {
    this.blockedReason = blockedReason;
  }

  public String getCancelReason() {
    return cancelReason;
  }

  public void setCancelReason(String cancelReason) {
    this.cancelReason = cancelReason;
  }

  public String getPriority() {
    return priority;
  }

  public void setPriority(String priority) {
    this.priority = priority;
  }

  public String getCreatorMemberId() {
    return creatorMemberId;
  }

  public void setCreatorMemberId(String creatorMemberId) {
    this.creatorMemberId = creatorMemberId;
  }

  public String getBusinessOwnerMemberId() {
    return businessOwnerMemberId;
  }

  public void setBusinessOwnerMemberId(String businessOwnerMemberId) {
    this.businessOwnerMemberId = businessOwnerMemberId;
  }

  public String getAssigneeMemberId() {
    return assigneeMemberId;
  }

  public void setAssigneeMemberId(String assigneeMemberId) {
    this.assigneeMemberId = assigneeMemberId;
  }

  public String getAcceptorMemberId() {
    return acceptorMemberId;
  }

  public void setAcceptorMemberId(String acceptorMemberId) {
    this.acceptorMemberId = acceptorMemberId;
  }

  public String getAcceptanceMode() {
    return acceptanceMode;
  }

  public void setAcceptanceMode(String acceptanceMode) {
    this.acceptanceMode = acceptanceMode;
  }

  public LocalDateTime getDueAt() {
    return dueAt;
  }

  public void setDueAt(LocalDateTime dueAt) {
    this.dueAt = dueAt;
  }

  public LocalDateTime getStartedAt() {
    return startedAt;
  }

  public void setStartedAt(LocalDateTime startedAt) {
    this.startedAt = startedAt;
  }

  public LocalDateTime getCompletedAt() {
    return completedAt;
  }

  public void setCompletedAt(LocalDateTime completedAt) {
    this.completedAt = completedAt;
  }

  public Integer getCurrentRound() {
    return currentRound;
  }

  public void setCurrentRound(Integer currentRound) {
    this.currentRound = currentRound;
  }

  public String getConversationId() {
    return conversationId;
  }

  public void setConversationId(String conversationId) {
    this.conversationId = conversationId;
  }

  public String getWorkspaceId() {
    return workspaceId;
  }

  public void setWorkspaceId(String workspaceId) {
    this.workspaceId = workspaceId;
  }

  public String getSourceConversationId() {
    return sourceConversationId;
  }

  public void setSourceConversationId(String sourceConversationId) {
    this.sourceConversationId = sourceConversationId;
  }

  public String getSourceMessageIdsJson() {
    return sourceMessageIdsJson;
  }

  public void setSourceMessageIdsJson(String sourceMessageIdsJson) {
    this.sourceMessageIdsJson = sourceMessageIdsJson;
  }

  public Boolean getArchived() {
    return archived;
  }

  public void setArchived(Boolean archived) {
    this.archived = archived;
  }

  public LocalDateTime getArchivedAt() {
    return archivedAt;
  }

  public void setArchivedAt(LocalDateTime archivedAt) {
    this.archivedAt = archivedAt;
  }

  public Integer getVersion() {
    return version;
  }

  public void setVersion(Integer version) {
    this.version = version;
  }
}

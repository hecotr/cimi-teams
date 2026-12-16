package com.cimi.teams.approval.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/**
 * 统一真人待办持久化实体，映射 {@code ap_human_todo} 表（{@code phase1-db-schema.md §12.1}）。
 *
 * <p>继承 {@link BaseEntity} 获得 6 个公共审计与逻辑删除字段，并通过 {@code @Version} 与显式 CAS 更新语句实现多入口唯一决定。
 */
@TableName("ap_human_todo")
public class HumanTodoEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /**
   * 待办类型（{@code PERMISSION_APPROVAL}/{@code TASK_ACCEPTANCE}/{@code GUARD_CONTINUE}/{@code
   * CLARIFICATION}/{@code GENERAL_APPROVAL}）。
   */
  @TableField("kind")
  private String kind;

  /** 待办标题。 */
  @TableField("title")
  private String title;

  /** 待办结构化详情 JSON（对应 PostgreSQL {@code jsonb}）。 */
  @TableField("content")
  private String content;

  /** 所属团队 ID。 */
  @TableField("team_id")
  private String teamId;

  /** 所属协作会话 ID。 */
  @TableField("team_session_id")
  private String teamSessionId;

  /** 关联任务 ID。 */
  @TableField("task_id")
  private String taskId;

  /**
   * 决定针对的对象类型（{@code TASK}/{@code ACCEPTANCE_RECORD}/{@code PERMISSION_DECISION}/{@code
   * GUARD_EVENT}）。
   */
  @TableField("target_type")
  private String targetType;

  /** 决定针对的对象 ID。 */
  @TableField("target_id")
  private String targetId;

  /** 发起时目标对象的版本号。 */
  @TableField("target_version")
  private Integer targetVersion;

  /** 发起者成员 ID（人或 Agent）。 */
  @TableField("requested_by_member_id")
  private String requestedByMemberId;

  /** Agent 发起时关联的 Activation ID。 */
  @TableField("activation_id")
  private String activationId;

  /** 处理人用户 ID。 */
  @TableField("assignee_user_id")
  private String assigneeUserId;

  /** 逾期升级人用户 ID。 */
  @TableField("escalate_to_user_id")
  private String escalateToUserId;

  /** 截止时间（北京时间）。 */
  @TableField("due_at")
  private LocalDateTime dueAt;

  /** 逾期升级时间（北京时间）。 */
  @TableField("escalated_at")
  private LocalDateTime escalatedAt;

  /** 状态（{@code OPEN}/{@code DECIDED}/{@code EXPIRED}/{@code VOIDED}，R30）。 */
  @TableField("status")
  private String status;

  /** 决定取值。 */
  @TableField("decision")
  private String decision;

  /** 意见、驳回原因或答复内容。 */
  @TableField("decision_comment")
  private String decisionComment;

  /** 决定人用户 ID。 */
  @TableField("decided_by")
  private String decidedBy;

  /** 决定时间（北京时间）。 */
  @TableField("decided_at")
  private LocalDateTime decidedAt;

  /** 处理入口（{@code WORKBENCH}/{@code IM_CARD}/{@code PACK}/{@code SYSTEM}）。 */
  @TableField("decided_via")
  private String decidedVia;

  /** 作废原因（如 {@code ACTIVATION_ENDED}，R21）。 */
  @TableField("void_reason")
  private String voidReason;

  /** 群聊中的卡片消息 ID。 */
  @TableField("card_message_id")
  private String cardMessageId;

  /** 已读时间（仅改变通知阅读状态，TD-008）。 */
  @TableField("read_at")
  private LocalDateTime readAt;

  /** 乐观锁版本号。 */
  @Version
  @TableField("version")
  private Integer version;

  /**
   * 获取待办类型。
   *
   * @return 待办类型
   */
  public String getKind() {
    return kind;
  }

  /**
   * 设置待办类型。
   *
   * @param kind 待办类型
   */
  public void setKind(String kind) {
    this.kind = kind;
  }

  /**
   * 获取待办标题。
   *
   * @return 待办标题
   */
  public String getTitle() {
    return title;
  }

  /**
   * 设置待办标题。
   *
   * @param title 待办标题
   */
  public void setTitle(String title) {
    this.title = title;
  }

  /**
   * 获取结构化详情 JSON。
   *
   * @return 详情 JSON
   */
  public String getContent() {
    return content;
  }

  /**
   * 设置结构化详情 JSON。
   *
   * @param content 详情 JSON
   */
  public void setContent(String content) {
    this.content = content;
  }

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
   * 获取所属协作会话 ID。
   *
   * @return 协作会话 ID
   */
  public String getTeamSessionId() {
    return teamSessionId;
  }

  /**
   * 设置所属协作会话 ID。
   *
   * @param teamSessionId 协作会话 ID
   */
  public void setTeamSessionId(String teamSessionId) {
    this.teamSessionId = teamSessionId;
  }

  /**
   * 获取关联任务 ID。
   *
   * @return 任务 ID
   */
  public String getTaskId() {
    return taskId;
  }

  /**
   * 设置关联任务 ID。
   *
   * @param taskId 任务 ID
   */
  public void setTaskId(String taskId) {
    this.taskId = taskId;
  }

  /**
   * 获取目标对象类型。
   *
   * @return 目标对象类型
   */
  public String getTargetType() {
    return targetType;
  }

  /**
   * 设置目标对象类型。
   *
   * @param targetType 目标对象类型
   */
  public void setTargetType(String targetType) {
    this.targetType = targetType;
  }

  /**
   * 获取目标对象 ID。
   *
   * @return 目标对象 ID
   */
  public String getTargetId() {
    return targetId;
  }

  /**
   * 设置目标对象 ID。
   *
   * @param targetId 目标对象 ID
   */
  public void setTargetId(String targetId) {
    this.targetId = targetId;
  }

  /**
   * 获取目标对象版本号。
   *
   * @return 目标版本号
   */
  public Integer getTargetVersion() {
    return targetVersion;
  }

  /**
   * 设置目标对象版本号。
   *
   * @param targetVersion 目标版本号
   */
  public void setTargetVersion(Integer targetVersion) {
    this.targetVersion = targetVersion;
  }

  /**
   * 获取发起者成员 ID。
   *
   * @return 发起者成员 ID
   */
  public String getRequestedByMemberId() {
    return requestedByMemberId;
  }

  /**
   * 设置发起者成员 ID。
   *
   * @param requestedByMemberId 发起者成员 ID
   */
  public void setRequestedByMemberId(String requestedByMemberId) {
    this.requestedByMemberId = requestedByMemberId;
  }

  /**
   * 获取关联 Activation ID。
   *
   * @return Activation ID
   */
  public String getActivationId() {
    return activationId;
  }

  /**
   * 设置关联 Activation ID。
   *
   * @param activationId Activation ID
   */
  public void setActivationId(String activationId) {
    this.activationId = activationId;
  }

  /**
   * 获取处理人用户 ID。
   *
   * @return 处理人用户 ID
   */
  public String getAssigneeUserId() {
    return assigneeUserId;
  }

  /**
   * 设置处理人用户 ID。
   *
   * @param assigneeUserId 处理人用户 ID
   */
  public void setAssigneeUserId(String assigneeUserId) {
    this.assigneeUserId = assigneeUserId;
  }

  /**
   * 获取逾期升级人用户 ID。
   *
   * @return 升级人用户 ID
   */
  public String getEscalateToUserId() {
    return escalateToUserId;
  }

  /**
   * 设置逾期升级人用户 ID。
   *
   * @param escalateToUserId 升级人用户 ID
   */
  public void setEscalateToUserId(String escalateToUserId) {
    this.escalateToUserId = escalateToUserId;
  }

  /**
   * 获取截止时间。
   *
   * @return 截止时间
   */
  public LocalDateTime getDueAt() {
    return dueAt;
  }

  /**
   * 设置截止时间。
   *
   * @param dueAt 截止时间
   */
  public void setDueAt(LocalDateTime dueAt) {
    this.dueAt = dueAt;
  }

  /**
   * 获取逾期升级时间。
   *
   * @return 逾期升级时间
   */
  public LocalDateTime getEscalatedAt() {
    return escalatedAt;
  }

  /**
   * 设置逾期升级时间。
   *
   * @param escalatedAt 逾期升级时间
   */
  public void setEscalatedAt(LocalDateTime escalatedAt) {
    this.escalatedAt = escalatedAt;
  }

  /**
   * 获取待办状态。
   *
   * @return 状态编码
   */
  public String getStatus() {
    return status;
  }

  /**
   * 设置待办状态。
   *
   * @param status 状态编码
   */
  public void setStatus(String status) {
    this.status = status;
  }

  /**
   * 获取决定取值。
   *
   * @return 决定取值
   */
  public String getDecision() {
    return decision;
  }

  /**
   * 设置决定取值。
   *
   * @param decision 决定取值
   */
  public void setDecision(String decision) {
    this.decision = decision;
  }

  /**
   * 获取决定意见或答复内容。
   *
   * @return 意见或答复内容
   */
  public String getDecisionComment() {
    return decisionComment;
  }

  /**
   * 设置决定意见或答复内容。
   *
   * @param decisionComment 意见或答复内容
   */
  public void setDecisionComment(String decisionComment) {
    this.decisionComment = decisionComment;
  }

  /**
   * 获取决定人用户 ID。
   *
   * @return 决定人用户 ID
   */
  public String getDecidedBy() {
    return decidedBy;
  }

  /**
   * 设置决定人用户 ID。
   *
   * @param decidedBy 决定人用户 ID
   */
  public void setDecidedBy(String decidedBy) {
    this.decidedBy = decidedBy;
  }

  /**
   * 获取决定时间。
   *
   * @return 决定时间
   */
  public LocalDateTime getDecidedAt() {
    return decidedAt;
  }

  /**
   * 设置决定时间。
   *
   * @param decidedAt 决定时间
   */
  public void setDecidedAt(LocalDateTime decidedAt) {
    this.decidedAt = decidedAt;
  }

  /**
   * 获取处理入口。
   *
   * @return 处理入口
   */
  public String getDecidedVia() {
    return decidedVia;
  }

  /**
   * 设置处理入口。
   *
   * @param decidedVia 处理入口
   */
  public void setDecidedVia(String decidedVia) {
    this.decidedVia = decidedVia;
  }

  /**
   * 获取作废原因。
   *
   * @return 作废原因
   */
  public String getVoidReason() {
    return voidReason;
  }

  /**
   * 设置作废原因。
   *
   * @param voidReason 作废原因
   */
  public void setVoidReason(String voidReason) {
    this.voidReason = voidReason;
  }

  /**
   * 获取群聊卡片消息 ID。
   *
   * @return 卡片消息 ID
   */
  public String getCardMessageId() {
    return cardMessageId;
  }

  /**
   * 设置群聊卡片消息 ID。
   *
   * @param cardMessageId 卡片消息 ID
   */
  public void setCardMessageId(String cardMessageId) {
    this.cardMessageId = cardMessageId;
  }

  /**
   * 获取已读时间。
   *
   * @return 已读时间
   */
  public LocalDateTime getReadAt() {
    return readAt;
  }

  /**
   * 设置已读时间。
   *
   * @param readAt 已读时间
   */
  public void setReadAt(LocalDateTime readAt) {
    this.readAt = readAt;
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

package com.cimi.teams.approval.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/**
 * 审批决定审计记录持久化实体，映射 {@code ap_approval_decision} 表（TD-023）。
 *
 * <p>继承 {@link BaseEntity} 获得 6 个公共审计与逻辑删除字段；通过 {@code uk_ap_approval_decision_todo}
 * 保证同一待办仅存在一条有效决定审计记录。
 */
@TableName("ap_approval_decision")
public class ApprovalDecisionEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 关联待办 ID。 */
  @TableField("todo_id")
  private String todoId;

  /** 所属团队 ID。 */
  @TableField("team_id")
  private String teamId;

  /** 关联任务 ID。 */
  @TableField("task_id")
  private String taskId;

  /** 待办类型。 */
  @TableField("todo_kind")
  private String todoKind;

  /** 决定取值。 */
  @TableField("decision")
  private String decision;

  /** 意见、驳回原因或答复内容。 */
  @TableField("comment")
  private String comment;

  /** 决定人用户 ID。 */
  @TableField("decided_by")
  private String decidedBy;

  /** 处理入口（{@code WORKBENCH}/{@code IM_CARD}/{@code PACK}/{@code SYSTEM}）。 */
  @TableField("decided_via")
  private String decidedVia;

  /** 决定时间（北京时间）。 */
  @TableField("decided_at")
  private LocalDateTime decidedAt;

  /** 是否在成员会话内记住规则（仅权限审批生效）。 */
  @TableField("remember_in_session")
  private Boolean rememberInSession;

  /** 规则匹配模式提示。 */
  @TableField("pattern_hint")
  private String patternHint;

  /** 目标对象类型。 */
  @TableField("target_type")
  private String targetType;

  /** 目标对象 ID。 */
  @TableField("target_id")
  private String targetId;

  /**
   * 获取关联待办 ID。
   *
   * @return 待办 ID
   */
  public String getTodoId() {
    return todoId;
  }

  /**
   * 设置关联待办 ID。
   *
   * @param todoId 待办 ID
   */
  public void setTodoId(String todoId) {
    this.todoId = todoId;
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
   * 获取待办类型。
   *
   * @return 待办类型
   */
  public String getTodoKind() {
    return todoKind;
  }

  /**
   * 设置待办类型。
   *
   * @param todoKind 待办类型
   */
  public void setTodoKind(String todoKind) {
    this.todoKind = todoKind;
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
   * 获取意见或答复内容。
   *
   * @return 意见或答复内容
   */
  public String getComment() {
    return comment;
  }

  /**
   * 设置意见或答复内容。
   *
   * @param comment 意见或答复内容
   */
  public void setComment(String comment) {
    this.comment = comment;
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
   * 获取是否记住会话规则标志。
   *
   * @return 是否记住
   */
  public Boolean getRememberInSession() {
    return rememberInSession;
  }

  /**
   * 设置是否记住会话规则标志。
   *
   * @param rememberInSession 是否记住
   */
  public void setRememberInSession(Boolean rememberInSession) {
    this.rememberInSession = rememberInSession;
  }

  /**
   * 获取模式提示。
   *
   * @return 模式提示
   */
  public String getPatternHint() {
    return patternHint;
  }

  /**
   * 设置模式提示。
   *
   * @param patternHint 模式提示
   */
  public void setPatternHint(String patternHint) {
    this.patternHint = patternHint;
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
}

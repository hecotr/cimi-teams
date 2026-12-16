package com.cimi.teams.agent.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/**
 * 工具权限决策记录持久化实体，映射 {@code agt_permission_decision} 表（{@code phase1-db-schema.md §5.5}）。
 *
 * <p>包含 R21 要求的 {@code pattern_hint} 列以及 {@code source=VOIDED} 终态作废语义。
 */
@TableName("agt_permission_decision")
public class PermissionDecisionEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 所属 Activation ID。 */
  @TableField("activation_id")
  private String activationId;

  /** 所属成员会话 ID。 */
  @TableField("member_session_id")
  private String memberSessionId;

  /** 提供方给出的工具调用 ID（与 {@code activation_id} 构成联合唯一键）。 */
  @TableField("tool_call_id")
  private String toolCallId;

  /** 工具类型。 */
  @TableField("tool_kind")
  private String toolKind;

  /** 工具调用标题。 */
  @TableField("tool_title")
  private String toolTitle;

  /** 脱敏后的参数摘要（限长 2000 字）。 */
  @TableField("args_digest")
  private String argsDigest;

  /** 建议写入会话级规则的匹配模式提示（来自 Worker {@code rule_pattern_hint}，R21）。 */
  @TableField("pattern_hint")
  private String patternHint;

  /**
   * 决策结果（{@code ALLOW_ONCE} / {@code ALLOW_ALWAYS} / {@code REJECT_ONCE} / {@code
   * REJECT_ALWAYS}；待人工或作废时为空）。
   */
  @TableField("decision")
  private String decision;

  /**
   * 决策来源（{@code PLATFORM_DENY} / {@code AGENT_POLICY} / {@code SESSION_RULE} / {@code HUMAN} /
   * {@code TIMEOUT} / {@code VOIDED}）。
   */
  @TableField("source")
  private String source;

  /** 转人工时的真人待办 ID。 */
  @TableField("todo_id")
  private String todoId;

  /** 人工决策人用户 ID。 */
  @TableField("decided_by")
  private String decidedBy;

  /** 请求时间（北京时间）。 */
  @TableField("requested_at")
  private LocalDateTime requestedAt;

  /** 决出或作废时间（北京时间）。 */
  @TableField("decided_at")
  private LocalDateTime decidedAt;

  /**
   * 获取 Activation ID。
   *
   * @return Activation ID
   */
  public String getActivationId() {
    return activationId;
  }

  /**
   * 设置 Activation ID。
   *
   * @param activationId Activation ID
   */
  public void setActivationId(String activationId) {
    this.activationId = activationId;
  }

  /**
   * 获取成员会话 ID。
   *
   * @return 成员会话 ID
   */
  public String getMemberSessionId() {
    return memberSessionId;
  }

  /**
   * 设置成员会话 ID。
   *
   * @param memberSessionId 成员会话 ID
   */
  public void setMemberSessionId(String memberSessionId) {
    this.memberSessionId = memberSessionId;
  }

  /**
   * 获取工具调用 ID。
   *
   * @return 工具调用 ID
   */
  public String getToolCallId() {
    return toolCallId;
  }

  /**
   * 设置工具调用 ID。
   *
   * @param toolCallId 工具调用 ID
   */
  public void setToolCallId(String toolCallId) {
    this.toolCallId = toolCallId;
  }

  /**
   * 获取工具类型。
   *
   * @return 工具类型
   */
  public String getToolKind() {
    return toolKind;
  }

  /**
   * 设置工具类型。
   *
   * @param toolKind 工具类型
   */
  public void setToolKind(String toolKind) {
    this.toolKind = toolKind;
  }

  /**
   * 获取工具调用标题。
   *
   * @return 工具调用标题
   */
  public String getToolTitle() {
    return toolTitle;
  }

  /**
   * 设置工具调用标题。
   *
   * @param toolTitle 工具调用标题
   */
  public void setToolTitle(String toolTitle) {
    this.toolTitle = toolTitle;
  }

  /**
   * 获取参数摘要。
   *
   * @return 参数摘要
   */
  public String getArgsDigest() {
    return argsDigest;
  }

  /**
   * 设置参数摘要。
   *
   * @param argsDigest 参数摘要
   */
  public void setArgsDigest(String argsDigest) {
    this.argsDigest = argsDigest;
  }

  /**
   * 获取会话规则匹配模式提示（R21）。
   *
   * @return 模式提示
   */
  public String getPatternHint() {
    return patternHint;
  }

  /**
   * 设置会话规则匹配模式提示（R21）。
   *
   * @param patternHint 模式提示
   */
  public void setPatternHint(String patternHint) {
    this.patternHint = patternHint;
  }

  /**
   * 获取决策结果。
   *
   * @return 决策结果
   */
  public String getDecision() {
    return decision;
  }

  /**
   * 设置决策结果。
   *
   * @param decision 决策结果
   */
  public void setDecision(String decision) {
    this.decision = decision;
  }

  /**
   * 获取决策来源。
   *
   * @return 决策来源
   */
  public String getSource() {
    return source;
  }

  /**
   * 设置决策来源。
   *
   * @param source 决策来源
   */
  public void setSource(String source) {
    this.source = source;
  }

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
   * 获取人工决策人 ID。
   *
   * @return 人工决策人 ID
   */
  public String getDecidedBy() {
    return decidedBy;
  }

  /**
   * 设置人工决策人 ID。
   *
   * @param decidedBy 人工决策人 ID
   */
  public void setDecidedBy(String decidedBy) {
    this.decidedBy = decidedBy;
  }

  /**
   * 获取请求时间。
   *
   * @return 请求时间
   */
  public LocalDateTime getRequestedAt() {
    return requestedAt;
  }

  /**
   * 设置请求时间。
   *
   * @param requestedAt 请求时间
   */
  public void setRequestedAt(LocalDateTime requestedAt) {
    this.requestedAt = requestedAt;
  }

  /**
   * 获取决出或作废时间。
   *
   * @return 决出或作废时间
   */
  public LocalDateTime getDecidedAt() {
    return decidedAt;
  }

  /**
   * 设置决出或作废时间。
   *
   * @param decidedAt 决出或作废时间
   */
  public void setDecidedAt(LocalDateTime decidedAt) {
    this.decidedAt = decidedAt;
  }
}

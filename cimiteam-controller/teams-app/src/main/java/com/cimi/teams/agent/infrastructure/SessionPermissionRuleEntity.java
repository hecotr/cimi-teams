package com.cimi.teams.agent.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/**
 * 会话级权限规则持久化实体，映射 {@code agt_session_permission_rule} 表（{@code phase1-db-schema.md §5.4}）。
 *
 * <p>仅在所属 {@code member_session_id} 内生效，可查看与撤销，永不写为全局放行。
 */
@TableName("agt_session_permission_rule")
public class SessionPermissionRuleEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 所属成员会话 ID。 */
  @TableField("member_session_id")
  private String memberSessionId;

  /** 工具类型（如 {@code bash}、{@code edit}、{@code webfetch}）。 */
  @TableField("tool_kind")
  private String toolKind;

  /** 匹配模式（命令前缀、路径前缀或通配符；为空表示该工具全部）。 */
  @TableField("pattern")
  private String pattern;

  /** 记住的决策（{@code ALLOW_ALWAYS} / {@code REJECT_ALWAYS}）。 */
  @TableField("decision")
  private String decision;

  /** 来源人工待办 ID。 */
  @TableField("source_todo_id")
  private String sourceTodoId;

  /** 撤销时间（北京时间，未撤销时为空）。 */
  @TableField("revoked_at")
  private LocalDateTime revokedAt;

  /** 撤销操作人 ID。 */
  @TableField("revoked_by")
  private String revokedBy;

  /**
   * 获取所属成员会话 ID。
   *
   * @return 成员会话 ID
   */
  public String getMemberSessionId() {
    return memberSessionId;
  }

  /**
   * 设置所属成员会话 ID。
   *
   * @param memberSessionId 成员会话 ID
   */
  public void setMemberSessionId(String memberSessionId) {
    this.memberSessionId = memberSessionId;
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
   * 获取匹配模式。
   *
   * @return 匹配模式
   */
  public String getPattern() {
    return pattern;
  }

  /**
   * 设置匹配模式。
   *
   * @param pattern 匹配模式
   */
  public void setPattern(String pattern) {
    this.pattern = pattern;
  }

  /**
   * 获取记住的决策。
   *
   * @return 记住的决策
   */
  public String getDecision() {
    return decision;
  }

  /**
   * 设置记住的决策。
   *
   * @param decision 记住的决策
   */
  public void setDecision(String decision) {
    this.decision = decision;
  }

  /**
   * 获取来源人工待办 ID。
   *
   * @return 来源待办 ID
   */
  public String getSourceTodoId() {
    return sourceTodoId;
  }

  /**
   * 设置来源人工待办 ID。
   *
   * @param sourceTodoId 来源待办 ID
   */
  public void setSourceTodoId(String sourceTodoId) {
    this.sourceTodoId = sourceTodoId;
  }

  /**
   * 获取撤销时间。
   *
   * @return 撤销时间
   */
  public LocalDateTime getRevokedAt() {
    return revokedAt;
  }

  /**
   * 设置撤销时间。
   *
   * @param revokedAt 撤销时间
   */
  public void setRevokedAt(LocalDateTime revokedAt) {
    this.revokedAt = revokedAt;
  }

  /**
   * 获取撤销操作人 ID。
   *
   * @return 撤销操作人 ID
   */
  public String getRevokedBy() {
    return revokedBy;
  }

  /**
   * 设置撤销操作人 ID。
   *
   * @param revokedBy 撤销操作人 ID
   */
  public void setRevokedBy(String revokedBy) {
    this.revokedBy = revokedBy;
  }
}

package com.cimi.teams.guard.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;

/**
 * 防护拦截记录持久化实体，映射 {@code gd_guard_event} 表（{@code phase1-db-schema.md §9.2}）。
 *
 * <p>继承 {@link BaseEntity} 获得全部 6 个公共字段（{@code id}、{@code is_delete}、{@code create_by}、{@code
 * create_time}、{@code update_by}、{@code update_time}）。
 */
@TableName("gd_guard_event")
public class GuardEventEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 所属团队 ID。 */
  @TableField("team_id")
  private String teamId;

  /** 所属协作会话 ID。 */
  @TableField("team_session_id")
  private String teamSessionId;

  /** 命中规则编码（{@code CHAIN_DEPTH}/{@code ROUND_TRIP}/{@code TASK_FENCE}/{@code CONCURRENCY}）。 */
  @TableField("rule")
  private String rule;

  /** 防护动作（{@code BLOCK}/{@code WARN}）。 */
  @TableField("action")
  private String action;

  /** 上下文详情 JSON（成员、消息、阈值与当前值，对应 PostgreSQL {@code jsonb}）。 */
  @TableField("subject")
  private String subject;

  /** 生成的 {@code GUARD_CONTINUE} 真人待办 ID。 */
  @TableField("todo_id")
  private String todoId;

  /** 人工确认后是否已解决。 */
  @TableField("resolved")
  private Boolean resolved;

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
   * 获取命中规则编码。
   *
   * @return 规则编码
   */
  public String getRule() {
    return rule;
  }

  /**
   * 设置命中规则编码。
   *
   * @param rule 规则编码
   */
  public void setRule(String rule) {
    this.rule = rule;
  }

  /**
   * 获取防护动作。
   *
   * @return 动作编码
   */
  public String getAction() {
    return action;
  }

  /**
   * 设置防护动作。
   *
   * @param action 动作编码
   */
  public void setAction(String action) {
    this.action = action;
  }

  /**
   * 获取上下文详情 JSON。
   *
   * @return 上下文 JSON
   */
  public String getSubject() {
    return subject;
  }

  /**
   * 设置上下文详情 JSON。
   *
   * @param subject 上下文 JSON
   */
  public void setSubject(String subject) {
    this.subject = subject;
  }

  /**
   * 获取关联的真人待办 ID。
   *
   * @return 待办 ID
   */
  public String getTodoId() {
    return todoId;
  }

  /**
   * 设置关联的真人待办 ID。
   *
   * @param todoId 待办 ID
   */
  public void setTodoId(String todoId) {
    this.todoId = todoId;
  }

  /**
   * 获取是否已解决标识。
   *
   * @return 已解决返回 {@code true}
   */
  public Boolean getResolved() {
    return resolved;
  }

  /**
   * 设置是否已解决标识。
   *
   * @param resolved 是否已解决
   */
  public void setResolved(Boolean resolved) {
    this.resolved = resolved;
  }
}

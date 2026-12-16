package com.cimi.teams.router.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;

/**
 * 消息路由决策持久化实体，映射 {@code rt_route_decision} 表（{@code phase1-db-schema.md §9.1}）。
 *
 * <p>继承 {@link BaseEntity} 获得全部 6 个公共字段（{@code id}、{@code is_delete}、{@code create_by}、{@code
 * create_time}、{@code update_by}、{@code update_time}）。
 */
@TableName("rt_route_decision")
public class RouteDecisionEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 关联消息 ID（逻辑删除范围内唯一）。 */
  @TableField("message_id")
  private String messageId;

  /** 所属 IM 会话 ID。 */
  @TableField("conversation_id")
  private String conversationId;

  /** 所属协作会话 ID。 */
  @TableField("team_session_id")
  private String teamSessionId;

  /** 执行路径（{@code NONE} / {@code FAST} / {@code SLOW}）。 */
  @TableField("path")
  private String path;

  /** 被唤醒的目标 Agent 成员 ID 列表 JSON（对应 PostgreSQL {@code jsonb}）。 */
  @TableField("targets")
  private String targets;

  /** 命中规则编码。 */
  @TableField("rule_code")
  private String ruleCode;

  /** 协作定义或规则版本号。 */
  @TableField("rule_version")
  private String ruleVersion;

  /** 可读决策理由。 */
  @TableField("reason")
  private String reason;

  /** 是否被 Guard 防护门禁拦截。 */
  @TableField("blocked_by_guard")
  private Boolean blockedByGuard;

  /**
   * 获取消息 ID。
   *
   * @return 消息 ID
   */
  public String getMessageId() {
    return messageId;
  }

  /**
   * 设置消息 ID。
   *
   * @param messageId 消息 ID
   */
  public void setMessageId(String messageId) {
    this.messageId = messageId;
  }

  /**
   * 获取所属 IM 会话 ID。
   *
   * @return 会话 ID
   */
  public String getConversationId() {
    return conversationId;
  }

  /**
   * 设置所属 IM 会话 ID。
   *
   * @param conversationId 会话 ID
   */
  public void setConversationId(String conversationId) {
    this.conversationId = conversationId;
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
   * 获取路由执行路径。
   *
   * @return 路径编码
   */
  public String getPath() {
    return path;
  }

  /**
   * 设置路由执行路径。
   *
   * @param path 路径编码
   */
  public void setPath(String path) {
    this.path = path;
  }

  /**
   * 获取目标成员 ID 列表 JSON。
   *
   * @return 目标列表 JSON
   */
  public String getTargets() {
    return targets;
  }

  /**
   * 设置目标成员 ID 列表 JSON。
   *
   * @param targets 目标列表 JSON
   */
  public void setTargets(String targets) {
    this.targets = targets;
  }

  /**
   * 获取命中规则编码。
   *
   * @return 规则编码
   */
  public String getRuleCode() {
    return ruleCode;
  }

  /**
   * 设置命中规则编码。
   *
   * @param ruleCode 规则编码
   */
  public void setRuleCode(String ruleCode) {
    this.ruleCode = ruleCode;
  }

  /**
   * 获取规则版本标识。
   *
   * @return 规则版本
   */
  public String getRuleVersion() {
    return ruleVersion;
  }

  /**
   * 设置规则版本标识。
   *
   * @param ruleVersion 规则版本
   */
  public void setRuleVersion(String ruleVersion) {
    this.ruleVersion = ruleVersion;
  }

  /**
   * 获取决策理由。
   *
   * @return 决策理由
   */
  public String getReason() {
    return reason;
  }

  /**
   * 设置决策理由。
   *
   * @param reason 决策理由
   */
  public void setReason(String reason) {
    this.reason = reason;
  }

  /**
   * 获取是否被 Guard 拦截标记。
   *
   * @return 被拦截返回 {@code true}
   */
  public Boolean getBlockedByGuard() {
    return blockedByGuard;
  }

  /**
   * 设置是否被 Guard 拦截标记。
   *
   * @param blockedByGuard 是否被拦截
   */
  public void setBlockedByGuard(Boolean blockedByGuard) {
    this.blockedByGuard = blockedByGuard;
  }
}

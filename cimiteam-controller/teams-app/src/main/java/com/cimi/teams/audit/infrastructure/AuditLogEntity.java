package com.cimi.teams.audit.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;

/**
 * 审计日志持久化实体，映射 {@code aud_audit_log} 表（{@code phase1-db-schema.md §16.2}）。
 *
 * <p>继承 {@link BaseEntity} 获得 6 个公共审计与逻辑删除字段；该表为只追加审计记录表。
 */
@TableName("aud_audit_log")
public class AuditLogEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 操作人 ID。 */
  @TableField("actor_id")
  private String actorId;

  /** 操作人类型（{@code USER}/{@code AGENT}/{@code SYSTEM}）。 */
  @TableField("actor_type")
  private String actorType;

  /** 操作人展示名（冗余，便于查询展示）。 */
  @TableField("actor_name")
  private String actorName;

  /** 动作编码（如 {@code team.member.remove}、{@code todo.decide}）。 */
  @TableField("action")
  private String action;

  /** 资源类型。 */
  @TableField("resource_type")
  private String resourceType;

  /** 资源 ID。 */
  @TableField("resource_id")
  private String resourceId;

  /** 所属团队 ID。 */
  @TableField("team_id")
  private String teamId;

  /** 变更摘要（已脱敏）。 */
  @TableField("summary")
  private String summary;

  /** 客户端 IP。 */
  @TableField("client_ip")
  private String clientIp;

  /** 调用来源（{@code WEB}/{@code MCP}/{@code GRPC}/{@code SYSTEM}）。 */
  @TableField("source")
  private String source;

  /** 分布式追踪 Trace ID。 */
  @TableField("trace_id")
  private String traceId;

  /** 执行结果（{@code SUCCESS}/{@code DENIED}/{@code FAILED}）。 */
  @TableField("result")
  private String result;

  /**
   * 获取操作人 ID。
   *
   * @return 操作人 ID
   */
  public String getActorId() {
    return actorId;
  }

  /**
   * 设置操作人 ID。
   *
   * @param actorId 操作人 ID
   */
  public void setActorId(String actorId) {
    this.actorId = actorId;
  }

  /**
   * 获取操作人类型。
   *
   * @return 操作人类型
   */
  public String getActorType() {
    return actorType;
  }

  /**
   * 设置操作人类型。
   *
   * @param actorType 操作人类型
   */
  public void setActorType(String actorType) {
    this.actorType = actorType;
  }

  /**
   * 获取操作人展示名。
   *
   * @return 操作人展示名
   */
  public String getActorName() {
    return actorName;
  }

  /**
   * 设置操作人展示名。
   *
   * @param actorName 操作人展示名
   */
  public void setActorName(String actorName) {
    this.actorName = actorName;
  }

  /**
   * 获取动作编码。
   *
   * @return 动作编码
   */
  public String getAction() {
    return action;
  }

  /**
   * 设置动作编码。
   *
   * @param action 动作编码
   */
  public void setAction(String action) {
    this.action = action;
  }

  /**
   * 获取资源类型。
   *
   * @return 资源类型
   */
  public String getResourceType() {
    return resourceType;
  }

  /**
   * 设置资源类型。
   *
   * @param resourceType 资源类型
   */
  public void setResourceType(String resourceType) {
    this.resourceType = resourceType;
  }

  /**
   * 获取资源 ID。
   *
   * @return 资源 ID
   */
  public String getResourceId() {
    return resourceId;
  }

  /**
   * 设置资源 ID。
   *
   * @param resourceId 资源 ID
   */
  public void setResourceId(String resourceId) {
    this.resourceId = resourceId;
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
   * 获取变更摘要。
   *
   * @return 变更摘要
   */
  public String getSummary() {
    return summary;
  }

  /**
   * 设置变更摘要。
   *
   * @param summary 变更摘要
   */
  public void setSummary(String summary) {
    this.summary = summary;
  }

  /**
   * 获取客户端 IP。
   *
   * @return 客户端 IP
   */
  public String getClientIp() {
    return clientIp;
  }

  /**
   * 设置客户端 IP。
   *
   * @param clientIp 客户端 IP
   */
  public void setClientIp(String clientIp) {
    this.clientIp = clientIp;
  }

  /**
   * 获取调用来源。
   *
   * @return 调用来源
   */
  public String getSource() {
    return source;
  }

  /**
   * 设置调用来源。
   *
   * @param source 调用来源
   */
  public void setSource(String source) {
    this.source = source;
  }

  /**
   * 获取分布式追踪 Trace ID。
   *
   * @return Trace ID
   */
  public String getTraceId() {
    return traceId;
  }

  /**
   * 设置分布式追踪 Trace ID。
   *
   * @param traceId Trace ID
   */
  public void setTraceId(String traceId) {
    this.traceId = traceId;
  }

  /**
   * 获取执行结果。
   *
   * @return 执行结果
   */
  public String getResult() {
    return result;
  }

  /**
   * 设置执行结果。
   *
   * @param result 执行结果
   */
  public void setResult(String result) {
    this.result = result;
  }
}

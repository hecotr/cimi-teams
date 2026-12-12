package com.cimi.teams.event.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;

/**
 * 领域事件存储持久化实体，映射 {@code ev_event_store} 表（{@code phase1-db-schema.md §15.1}）。
 *
 * <p>继承 {@link BaseEntity} 获得 6 个公共审计与逻辑删除字段；该表为只追加事件日志表。
 */
@TableName("ev_event_store")
public class EventStoreEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 事件类型（如 {@code task.status_changed}、{@code message.created}）。 */
  @TableField("type")
  private String type;

  /** 事件 Schema 版本。 */
  @TableField("schema_version")
  private Integer schemaVersion;

  /** 聚合根类型。 */
  @TableField("aggregate_type")
  private String aggregateType;

  /** 聚合根 ID。 */
  @TableField("aggregate_id")
  private String aggregateId;

  /** 聚合根版本号。 */
  @TableField("aggregate_version")
  private Integer aggregateVersion;

  /** 所属团队 ID。 */
  @TableField("team_id")
  private String teamId;

  /** 所属协作会话 ID。 */
  @TableField("team_session_id")
  private String teamSessionId;

  /** 关联任务 ID。 */
  @TableField("task_id")
  private String taskId;

  /** 操作者 ID。 */
  @TableField("actor_id")
  private String actorId;

  /** 操作者类型。 */
  @TableField("actor_type")
  private String actorType;

  /** 事件载荷 JSON（对应 PostgreSQL {@code jsonb}）。 */
  @TableField("payload")
  private String payload;

  /** 因果事件 ID。 */
  @TableField("causation_id")
  private String causationId;

  /** 关联链路 ID。 */
  @TableField("correlation_id")
  private String correlationId;

  /** 分布式追踪 Trace ID。 */
  @TableField("trace_id")
  private String traceId;

  /**
   * 获取事件类型。
   *
   * @return 事件类型
   */
  public String getType() {
    return type;
  }

  /**
   * 设置事件类型。
   *
   * @param type 事件类型
   */
  public void setType(String type) {
    this.type = type;
  }

  /**
   * 获取 Schema 版本号。
   *
   * @return Schema 版本号
   */
  public Integer getSchemaVersion() {
    return schemaVersion;
  }

  /**
   * 设置 Schema 版本号。
   *
   * @param schemaVersion Schema 版本号
   */
  public void setSchemaVersion(Integer schemaVersion) {
    this.schemaVersion = schemaVersion;
  }

  /**
   * 获取聚合根类型。
   *
   * @return 聚合根类型
   */
  public String getAggregateType() {
    return aggregateType;
  }

  /**
   * 设置聚合根类型。
   *
   * @param aggregateType 聚合根类型
   */
  public void setAggregateType(String aggregateType) {
    this.aggregateType = aggregateType;
  }

  /**
   * 获取聚合根 ID。
   *
   * @return 聚合根 ID
   */
  public String getAggregateId() {
    return aggregateId;
  }

  /**
   * 设置聚合根 ID。
   *
   * @param aggregateId 聚合根 ID
   */
  public void setAggregateId(String aggregateId) {
    this.aggregateId = aggregateId;
  }

  /**
   * 获取聚合根版本号。
   *
   * @return 聚合根版本号
   */
  public Integer getAggregateVersion() {
    return aggregateVersion;
  }

  /**
   * 设置聚合根版本号。
   *
   * @param aggregateVersion 聚合根版本号
   */
  public void setAggregateVersion(Integer aggregateVersion) {
    this.aggregateVersion = aggregateVersion;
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
   * @return 关联任务 ID
   */
  public String getTaskId() {
    return taskId;
  }

  /**
   * 设置关联任务 ID。
   *
   * @param taskId 关联任务 ID
   */
  public void setTaskId(String taskId) {
    this.taskId = taskId;
  }

  /**
   * 获取操作者 ID。
   *
   * @return 操作者 ID
   */
  public String getActorId() {
    return actorId;
  }

  /**
   * 设置操作者 ID。
   *
   * @param actorId 操作者 ID
   */
  public void setActorId(String actorId) {
    this.actorId = actorId;
  }

  /**
   * 获取操作者类型。
   *
   * @return 操作者类型
   */
  public String getActorType() {
    return actorType;
  }

  /**
   * 设置操作者类型。
   *
   * @param actorType 操作者类型
   */
  public void setActorType(String actorType) {
    this.actorType = actorType;
  }

  /**
   * 获取事件载荷 JSON。
   *
   * @return 事件载荷 JSON
   */
  public String getPayload() {
    return payload;
  }

  /**
   * 设置事件载荷 JSON。
   *
   * @param payload 事件载荷 JSON
   */
  public void setPayload(String payload) {
    this.payload = payload;
  }

  /**
   * 获取因果事件 ID。
   *
   * @return 因果事件 ID
   */
  public String getCausationId() {
    return causationId;
  }

  /**
   * 设置因果事件 ID。
   *
   * @param causationId 因果事件 ID
   */
  public void setCausationId(String causationId) {
    this.causationId = causationId;
  }

  /**
   * 获取关联链路 ID。
   *
   * @return 关联链路 ID
   */
  public String getCorrelationId() {
    return correlationId;
  }

  /**
   * 设置关联链路 ID。
   *
   * @param correlationId 关联链路 ID
   */
  public void setCorrelationId(String correlationId) {
    this.correlationId = correlationId;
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
}

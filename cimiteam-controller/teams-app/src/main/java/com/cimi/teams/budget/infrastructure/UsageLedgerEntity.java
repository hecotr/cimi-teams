package com.cimi.teams.budget.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;

/**
 * 用量账本持久化实体，映射 {@code bg_usage_ledger} 表（{@code phase1-db-schema.md §15.3}，R7）。
 *
 * <p>继承 {@link BaseEntity} 获得 6 个公共审计与逻辑删除字段；包含 R7 冗余字段 {@code active_exec_ms}，便于预算模块在不跨模块 JOIN
 * {@code mb_activation} 的前提下直接汇总活跃执行时长。
 */
@TableName("bg_usage_ledger")
public class UsageLedgerEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 所属团队 ID。 */
  @TableField("team_id")
  private String teamId;

  /** 所属协作会话 ID。 */
  @TableField("team_session_id")
  private String teamSessionId;

  /** 关联任务 ID。 */
  @TableField("task_id")
  private String taskId;

  /** 根任务 ID。 */
  @TableField("root_task_id")
  private String rootTaskId;

  /** 团队成员 ID。 */
  @TableField("team_member_id")
  private String teamMemberId;

  /** 关联 Activation ID。 */
  @TableField("activation_id")
  private String activationId;

  /** 记账类型（{@code TURN}/{@code SUMMARY}）。 */
  @TableField("kind")
  private String kind;

  /** 模型标识。 */
  @TableField("model")
  private String model;

  /** 输入 Token 数。 */
  @TableField("cached_tokens")
  private Long cachedTokens;

  @TableField("input_tokens")
  private Long inputTokens;

  /** 输出 Token 数。 */
  @TableField("output_tokens")
  private Long outputTokens;

  /** 总耗时（毫秒）。 */
  @TableField("duration_ms")
  private Long durationMs;

  /** 不含人工/事件等待的活跃执行时长（毫秒，R7）。 */
  @TableField("active_exec_ms")
  private Long activeExecMs;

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
   * 获取根任务 ID。
   *
   * @return 根任务 ID
   */
  public String getRootTaskId() {
    return rootTaskId;
  }

  /**
   * 设置根任务 ID。
   *
   * @param rootTaskId 根任务 ID
   */
  public void setRootTaskId(String rootTaskId) {
    this.rootTaskId = rootTaskId;
  }

  /**
   * 获取团队成员 ID。
   *
   * @return 团队成员 ID
   */
  public String getTeamMemberId() {
    return teamMemberId;
  }

  /**
   * 设置团队成员 ID。
   *
   * @param teamMemberId 团队成员 ID
   */
  public void setTeamMemberId(String teamMemberId) {
    this.teamMemberId = teamMemberId;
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
   * 获取记账类型。
   *
   * @return 记账类型
   */
  public String getKind() {
    return kind;
  }

  /**
   * 设置记账类型。
   *
   * @param kind 记账类型
   */
  public void setKind(String kind) {
    this.kind = kind;
  }

  /**
   * 获取模型标识。
   *
   * @return 模型标识
   */
  public String getModel() {
    return model;
  }

  /**
   * 设置模型标识。
   *
   * @param model 模型标识
   */
  public void setModel(String model) {
    this.model = model;
  }

  /**
   * 获取输入 Token 数。
   *
   * @return 输入 Token 数
   */
  public Long getInputTokens() {
    return inputTokens;
  }

  /**
   * 设置输入 Token 数。
   *
   * @param inputTokens 输入 Token 数
   */
  public void setInputTokens(Long inputTokens) {
    this.inputTokens = inputTokens;
  }

  /**
   * 获取输出 Token 数。
   *
   * @return 输出 Token 数
   */
  public Long getOutputTokens() {
    return outputTokens;
  }

  /**
   * 设置输出 Token 数。
   *
   * @param outputTokens 输出 Token 数
   */
  public void setOutputTokens(Long outputTokens) {
    this.outputTokens = outputTokens;
  }

  /**
   * 获取总耗时（毫秒）。
   *
   * @return 总耗时（毫秒）
   */
  public Long getDurationMs() {
    return durationMs;
  }

  /**
   * 设置总耗时（毫秒）。
   *
   * @param durationMs 总耗时（毫秒）
   */
  public void setDurationMs(Long durationMs) {
    this.durationMs = durationMs;
  }

  /**
   * 获取活跃执行时长（毫秒，R7）。
   *
   * @return 活跃执行时长（毫秒）
   */
  public Long getActiveExecMs() {
    return activeExecMs;
  }

  /**
   * 设置活跃执行时长（毫秒，R7）。
   *
   * @param activeExecMs 活跃执行时长（毫秒）
   */
  public void setActiveExecMs(Long activeExecMs) {
    this.activeExecMs = activeExecMs;
  }

  public Long getCachedTokens() {
    return cachedTokens;
  }

  public void setCachedTokens(Long value) {
    cachedTokens = value;
  }
}

package com.cimi.teams.session.infrastructure;

import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/**
 * 团队协作会话实体，映射数据库表 {@code sess_team_session}。
 *
 * <p>对齐 {@code phase1-db-schema.md §7.1}，继承 {@link BaseEntity} 统一管理 6 个公共字段，并通过 {@code @Version}
 * 提供乐观锁并发控制。
 */
@TableName("sess_team_session")
public class TeamSessionEntity extends BaseEntity {

  private String teamId;
  private String kind;
  private String teamVersionId;
  private String collabDefinitionVersionId;
  private String snapshot;
  private String rootTaskId;
  private String conversationId;
  private String status;
  private Integer agentTurnCount;
  private LocalDateTime closedAt;

  @Version private Integer version;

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
   * 获取会话类型（{@code DISCUSSION} / {@code TASK}）。
   *
   * @return 会话类型
   */
  public String getKind() {
    return kind;
  }

  /**
   * 设置会话类型。
   *
   * @param kind 会话类型
   */
  public void setKind(String kind) {
    this.kind = kind;
  }

  /**
   * 获取启动时使用的团队版本 ID。
   *
   * @return 团队版本 ID
   */
  public String getTeamVersionId() {
    return teamVersionId;
  }

  /**
   * 设置启动时使用的团队版本 ID。
   *
   * @param teamVersionId 团队版本 ID
   */
  public void setTeamVersionId(String teamVersionId) {
    this.teamVersionId = teamVersionId;
  }

  /**
   * 获取启动时使用的协作定义版本 ID。
   *
   * @return 协作定义版本 ID
   */
  public String getCollabDefinitionVersionId() {
    return collabDefinitionVersionId;
  }

  /**
   * 设置启动时使用的协作定义版本 ID。
   *
   * @param collabDefinitionVersionId 协作定义版本 ID
   */
  public void setCollabDefinitionVersionId(String collabDefinitionVersionId) {
    this.collabDefinitionVersionId = collabDefinitionVersionId;
  }

  /**
   * 获取运行快照 JSON。
   *
   * @return 运行快照 JSON
   */
  public String getSnapshot() {
    return snapshot;
  }

  /**
   * 设置运行快照 JSON。
   *
   * @param snapshot 运行快照 JSON
   */
  public void setSnapshot(String snapshot) {
    this.snapshot = snapshot;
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
   * 获取绑定的 IM 会话 ID。
   *
   * @return IM 会话 ID
   */
  public String getConversationId() {
    return conversationId;
  }

  /**
   * 设置绑定的 IM 会话 ID。
   *
   * @param conversationId IM 会话 ID
   */
  public void setConversationId(String conversationId) {
    this.conversationId = conversationId;
  }

  /**
   * 获取会话状态。
   *
   * @return 会话状态
   */
  public String getStatus() {
    return status;
  }

  /**
   * 设置会话状态。
   *
   * @param status 会话状态
   */
  public void setStatus(String status) {
    this.status = status;
  }

  /**
   * 获取已发生的 Agent Turn 数。
   *
   * @return Agent Turn 数
   */
  public Integer getAgentTurnCount() {
    return agentTurnCount;
  }

  /**
   * 设置已发生的 Agent Turn 数。
   *
   * @param agentTurnCount Agent Turn 数
   */
  public void setAgentTurnCount(Integer agentTurnCount) {
    this.agentTurnCount = agentTurnCount;
  }

  /**
   * 获取关闭时间。
   *
   * @return 关闭时间
   */
  public LocalDateTime getClosedAt() {
    return closedAt;
  }

  /**
   * 设置关闭时间。
   *
   * @param closedAt 关闭时间
   */
  public void setClosedAt(LocalDateTime closedAt) {
    this.closedAt = closedAt;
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

package com.cimi.teams.session.infrastructure;

import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/**
 * Agent 成员会话实体，映射数据库表 {@code sess_member_session}。
 *
 * <p>对齐 {@code phase1-db-schema.md §7.2}，支持执行提供方会话 ID 绑定、R19 {@code consumed_seq} 消费游标推进与 R24 MCP
 * 凭证哈希及 {@code credential_worker_id} 持有者绑定。
 */
@TableName("sess_member_session")
public class MemberSessionEntity extends BaseEntity {

  private String teamSessionId;
  private String teamMemberId;
  private String agentDefinitionVersionId;
  private String providerCode;
  private String providerSessionId;
  private String status;
  private String pausedReason;
  private String mcpCredentialHash;
  private String credentialWorkerId;
  private LocalDateTime credentialIssuedAt;
  private LocalDateTime credentialExpiresAt;
  private LocalDateTime credentialRevokedAt;
  private Long consumedSeq;
  private LocalDateTime lastTurnAt;
  private String isolatedReason;

  @Version private Integer version;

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
   * 获取 Agent 团队成员 ID。
   *
   * @return 团队成员 ID
   */
  public String getTeamMemberId() {
    return teamMemberId;
  }

  /**
   * 设置 Agent 团队成员 ID。
   *
   * @param teamMemberId 团队成员 ID
   */
  public void setTeamMemberId(String teamMemberId) {
    this.teamMemberId = teamMemberId;
  }

  /**
   * 获取使用的 Agent 定义版本标识。
   *
   * @return Agent 定义版本标识
   */
  public String getAgentDefinitionVersionId() {
    return agentDefinitionVersionId;
  }

  /**
   * 设置使用的 Agent 定义版本标识。
   *
   * @param agentDefinitionVersionId Agent 定义版本标识
   */
  public void setAgentDefinitionVersionId(String agentDefinitionVersionId) {
    this.agentDefinitionVersionId = agentDefinitionVersionId;
  }

  /**
   * 获取执行提供方编码。
   *
   * @return 执行提供方编码
   */
  public String getProviderCode() {
    return providerCode;
  }

  /**
   * 设置执行提供方编码。
   *
   * @param providerCode 执行提供方编码
   */
  public void setProviderCode(String providerCode) {
    this.providerCode = providerCode;
  }

  /**
   * 获取执行提供方会话 ID（如 OpenCode ACP {@code sessionId}）。
   *
   * @return 执行提供方会话 ID
   */
  public String getProviderSessionId() {
    return providerSessionId;
  }

  /**
   * 设置执行提供方会话 ID。
   *
   * @param providerSessionId 执行提供方会话 ID
   */
  public void setProviderSessionId(String providerSessionId) {
    this.providerSessionId = providerSessionId;
  }

  /**
   * 获取成员会话状态。
   *
   * @return 成员会话状态
   */
  public String getStatus() {
    return status;
  }

  /**
   * 设置成员会话状态。
   *
   * @param status 成员会话状态
   */
  public void setStatus(String status) {
    this.status = status;
  }

  /**
   * 获取人工暂停原因。
   *
   * @return 暂停原因
   */
  public String getPausedReason() {
    return pausedReason;
  }

  /**
   * 设置人工暂停原因。
   *
   * @param pausedReason 暂停原因
   */
  public void setPausedReason(String pausedReason) {
    this.pausedReason = pausedReason;
  }

  /**
   * 获取 MCP 短期凭证 SHA-256 哈希。
   *
   * @return 凭证哈希
   */
  public String getMcpCredentialHash() {
    return mcpCredentialHash;
  }

  /**
   * 设置 MCP 短期凭证 SHA-256 哈希。
   *
   * @param mcpCredentialHash 凭证哈希
   */
  public void setMcpCredentialHash(String mcpCredentialHash) {
    this.mcpCredentialHash = mcpCredentialHash;
  }

  /**
   * 获取签发当前 MCP 凭证时绑定的 Worker ID（R24）。
   *
   * @return Worker ID
   */
  public String getCredentialWorkerId() {
    return credentialWorkerId;
  }

  /**
   * 设置签发当前 MCP 凭证时绑定的 Worker ID（R24）。
   *
   * @param credentialWorkerId Worker ID
   */
  public void setCredentialWorkerId(String credentialWorkerId) {
    this.credentialWorkerId = credentialWorkerId;
  }

  /**
   * 获取当前 MCP 凭证签发时间。
   *
   * @return 签发时间
   */
  public LocalDateTime getCredentialIssuedAt() {
    return credentialIssuedAt;
  }

  /**
   * 设置当前 MCP 凭证签发时间。
   *
   * @param credentialIssuedAt 签发时间
   */
  public void setCredentialIssuedAt(LocalDateTime credentialIssuedAt) {
    this.credentialIssuedAt = credentialIssuedAt;
  }

  /**
   * 获取当前 MCP 凭证过期时间。
   *
   * @return 过期时间
   */
  public LocalDateTime getCredentialExpiresAt() {
    return credentialExpiresAt;
  }

  /**
   * 设置当前 MCP 凭证过期时间。
   *
   * @param credentialExpiresAt 过期时间
   */
  public void setCredentialExpiresAt(LocalDateTime credentialExpiresAt) {
    this.credentialExpiresAt = credentialExpiresAt;
  }

  /**
   * 获取当前 MCP 凭证吊销时间。
   *
   * @return 吊销时间
   */
  public LocalDateTime getCredentialRevokedAt() {
    return credentialRevokedAt;
  }

  /**
   * 设置当前 MCP 凭证吊销时间。
   *
   * @param credentialRevokedAt 吊销时间
   */
  public void setCredentialRevokedAt(LocalDateTime credentialRevokedAt) {
    this.credentialRevokedAt = credentialRevokedAt;
  }

  /**
   * 获取已注入上下文的 IM 消息消费游标（R19）。
   *
   * @return 消费游标
   */
  public Long getConsumedSeq() {
    return consumedSeq;
  }

  /**
   * 设置已注入上下文的 IM 消息消费游标（R19）。
   *
   * @param consumedSeq 消费游标
   */
  public void setConsumedSeq(Long consumedSeq) {
    this.consumedSeq = consumedSeq;
  }

  /**
   * 获取最近一次 Turn 完成时间。
   *
   * @return 最近 Turn 完成时间
   */
  public LocalDateTime getLastTurnAt() {
    return lastTurnAt;
  }

  /**
   * 设置最近一次 Turn 完成时间。
   *
   * @param lastTurnAt 最近 Turn 完成时间
   */
  public void setLastTurnAt(LocalDateTime lastTurnAt) {
    this.lastTurnAt = lastTurnAt;
  }

  /**
   * 获取撤权或隔离关闭原因。
   *
   * @return 隔离原因
   */
  public String getIsolatedReason() {
    return isolatedReason;
  }

  /**
   * 设置撤权或隔离关闭原因。
   *
   * @param isolatedReason 隔离原因
   */
  public void setIsolatedReason(String isolatedReason) {
    this.isolatedReason = isolatedReason;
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

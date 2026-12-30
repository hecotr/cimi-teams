package com.cimi.teams.im.infrastructure;

import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/** 会话实体，映射数据库表 {@code im_conversation}。 */
@TableName("im_conversation")
public class ConversationEntity extends BaseEntity {

  private String teamId;
  private String teamSessionId;
  private String type;
  private String name;
  private String description;
  private Boolean isDefault;
  private String status;
  private String responseMode;
  private Boolean agentsCanRead;
  private String historyVisibility;
  private Long lastSeq;
  private String lastMessageId;
  private LocalDateTime lastMessageAt;
  private String lastMessagePreview;
  private LocalDateTime archivedAt;
  private Boolean archivedWithTeam;

  public Boolean getArchivedWithTeam() {
    return archivedWithTeam;
  }

  public void setArchivedWithTeam(Boolean value) {
    archivedWithTeam = value;
  }

  @Version private Integer version;

  public String getTeamId() {
    return teamId;
  }

  public void setTeamId(String teamId) {
    this.teamId = teamId;
  }

  public String getTeamSessionId() {
    return teamSessionId;
  }

  public void setTeamSessionId(String teamSessionId) {
    this.teamSessionId = teamSessionId;
  }

  public String getType() {
    return type;
  }

  public void setType(String type) {
    this.type = type;
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }

  public String getDescription() {
    return description;
  }

  public void setDescription(String description) {
    this.description = description;
  }

  public Boolean getIsDefault() {
    return isDefault;
  }

  public void setIsDefault(Boolean isDefault) {
    this.isDefault = isDefault;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public String getResponseMode() {
    return responseMode;
  }

  public void setResponseMode(String responseMode) {
    this.responseMode = responseMode;
  }

  public Boolean getAgentsCanRead() {
    return agentsCanRead;
  }

  public void setAgentsCanRead(Boolean agentsCanRead) {
    this.agentsCanRead = agentsCanRead;
  }

  public String getHistoryVisibility() {
    return historyVisibility;
  }

  public void setHistoryVisibility(String historyVisibility) {
    this.historyVisibility = historyVisibility;
  }

  public Long getLastSeq() {
    return lastSeq;
  }

  public void setLastSeq(Long lastSeq) {
    this.lastSeq = lastSeq;
  }

  public String getLastMessageId() {
    return lastMessageId;
  }

  public void setLastMessageId(String lastMessageId) {
    this.lastMessageId = lastMessageId;
  }

  public LocalDateTime getLastMessageAt() {
    return lastMessageAt;
  }

  public void setLastMessageAt(LocalDateTime lastMessageAt) {
    this.lastMessageAt = lastMessageAt;
  }

  public String getLastMessagePreview() {
    return lastMessagePreview;
  }

  public void setLastMessagePreview(String lastMessagePreview) {
    this.lastMessagePreview = lastMessagePreview;
  }

  public LocalDateTime getArchivedAt() {
    return archivedAt;
  }

  public void setArchivedAt(LocalDateTime archivedAt) {
    this.archivedAt = archivedAt;
  }

  public Integer getVersion() {
    return version;
  }

  public void setVersion(Integer version) {
    this.version = version;
  }

  private Boolean adminsOnly;

  private Boolean agentInitiation;

  public Boolean getAdminsOnly() {
    return adminsOnly;
  }

  public void setAdminsOnly(Boolean value) {
    adminsOnly = value;
  }

  public Boolean getAgentInitiation() {
    return agentInitiation;
  }

  public void setAgentInitiation(Boolean value) {
    agentInitiation = value;
  }
}

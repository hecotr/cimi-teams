package com.cimi.teams.org.infrastructure;

import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/** 团队实体，映射数据库表 {@code org_team}。 */
@TableName("org_team")
public class TeamEntity extends BaseEntity {

  private String projectId;
  private String clientKey;
  private String directAgentId;
  private String name;
  private String description;
  private String icon;
  private String status;
  private String ownerUserId;
  private String currentVersionId;
  private String collabDefinitionId;
  private String defaultConversationId;
  private Boolean hasRun;
  private LocalDateTime archivedAt;

  @Version private Integer version;

  public String getProjectId() {
    return projectId;
  }

  public void setProjectId(String projectId) {
    this.projectId = projectId;
  }

  public String getClientKey() {
    return clientKey;
  }

  public void setClientKey(String clientKey) {
    this.clientKey = clientKey;
  }

  public String getDirectAgentId() {
    return directAgentId;
  }

  public void setDirectAgentId(String directAgentId) {
    this.directAgentId = directAgentId;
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

  public String getIcon() {
    return icon;
  }

  public void setIcon(String icon) {
    this.icon = icon;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public String getOwnerUserId() {
    return ownerUserId;
  }

  public void setOwnerUserId(String ownerUserId) {
    this.ownerUserId = ownerUserId;
  }

  public String getCurrentVersionId() {
    return currentVersionId;
  }

  public void setCurrentVersionId(String currentVersionId) {
    this.currentVersionId = currentVersionId;
  }

  public String getCollabDefinitionId() {
    return collabDefinitionId;
  }

  public void setCollabDefinitionId(String collabDefinitionId) {
    this.collabDefinitionId = collabDefinitionId;
  }

  public String getDefaultConversationId() {
    return defaultConversationId;
  }

  public void setDefaultConversationId(String defaultConversationId) {
    this.defaultConversationId = defaultConversationId;
  }

  public Boolean getHasRun() {
    return hasRun;
  }

  public void setHasRun(Boolean hasRun) {
    this.hasRun = hasRun;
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
}

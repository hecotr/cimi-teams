package com.cimi.teams.org.application;

/**
 * 创建团队命令（TM-001）。
 *
 * @param projectId 所属项目 ID
 * @param name 团队名称
 * @param description 团队描述（可选）
 * @param icon 图标 URL 或编码（可选）
 * @param collabDefinitionId 协作定义 ID（可选，缺省使用内置默认协作定义）
 */
public record CreateTeamCommand(
    String projectId,
    String name,
    String description,
    String icon,
    String collabDefinitionId,
    String clientKey) {
  public CreateTeamCommand(
      String projectId, String name, String description, String icon, String collabDefinitionId) {
    this(projectId, name, description, icon, collabDefinitionId, null);
  }
}

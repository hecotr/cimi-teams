package com.cimi.teams.org.api;

import java.time.LocalDateTime;

/**
 * 团队摘要与详情 DTO（对外公开契约）。
 *
 * @param id 团队 ID
 * @param projectId 所属项目 ID
 * @param name 团队名称
 * @param description 团队描述
 * @param icon 图标 URL 或内置图标编码
 * @param status 团队状态（{@code ACTIVE} / {@code DISABLED} / {@code ARCHIVED}）
 * @param ownerUserId 团队所有者用户 ID
 * @param currentVersionId 当前生效版本 ID
 * @param collabDefinitionId 绑定的协作定义 ID
 * @param defaultConversationId 默认群组会话 ID
 * @param hasRun 是否运行过任务
 * @param archivedAt 归档时间
 * @param version 乐观锁版本号
 * @param memberCount 当前在团队中的成员数
 * @param createTime 创建时间
 * @param updateTime 更新时间
 */
public record TeamSummaryDto(
    String id,
    String projectId,
    String name,
    String description,
    String icon,
    String status,
    String ownerUserId,
    String currentVersionId,
    String collabDefinitionId,
    String defaultConversationId,
    boolean hasRun,
    LocalDateTime archivedAt,
    Integer version,
    long memberCount,
    LocalDateTime createTime,
    LocalDateTime updateTime,
    String clientKey,
    String directAgentId) {
  public TeamSummaryDto(
      String id,
      String projectId,
      String name,
      String description,
      String icon,
      String status,
      String ownerUserId,
      String currentVersionId,
      String collabDefinitionId,
      String defaultConversationId,
      boolean hasRun,
      LocalDateTime archivedAt,
      Integer version,
      long memberCount,
      LocalDateTime createTime,
      LocalDateTime updateTime) {
    this(
        id,
        projectId,
        name,
        description,
        icon,
        status,
        ownerUserId,
        currentVersionId,
        collabDefinitionId,
        defaultConversationId,
        hasRun,
        archivedAt,
        version,
        memberCount,
        createTime,
        updateTime,
        null,
        null);
  }
}

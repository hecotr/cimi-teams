package com.cimi.teams.project.api;

import java.util.Optional;

/**
 * 项目模块对外暴露的模块门面（Facade）契约。
 *
 * <p>供 {@code org}、{@code query} 等其他业务模块在遵守 Spring Modulith 边界的前提下查询项目状态与成员权限。
 */
public interface ProjectFacade {

  /**
   * 按项目 ID 查询项目摘要信息。
   *
   * @param projectId 项目 ID
   * @return 项目摘要，不存在时返回 {@link Optional#empty()}
   */
  Optional<ProjectSummaryDto> findById(String projectId);

  /**
   * 要求指定项目存在且处于活跃（{@code ACTIVE}）状态。
   *
   * @param projectId 项目 ID
   * @return 活跃项目摘要
   * @throws com.cimi.teams.platform.core.error.BizException 项目不存在时抛出 {@code COMMON_4040}，已归档时抛出
   *     {@code COMMON_4221}
   */
  ProjectSummaryDto requireActiveProject(String projectId);

  /**
   * 判断指定用户是否为该项目的有效成员。
   *
   * @param projectId 项目 ID
   * @param userId 用户 ID
   * @return 是项目成员返回 {@code true}
   */
  boolean isProjectMember(String projectId, String userId);

  boolean isContributor(String projectId, String userId);

  void acceptInvitation(String projectId, String userId, String role, String invitedBy);

  /**
   * 判断指定用户在该项目中是否拥有管理角色（{@code OWNER} 或 {@code ADMIN}）。
   *
   * @param projectId 项目 ID
   * @param userId 用户 ID
   * @return 拥有管理角色返回 {@code true}
   */
  boolean hasProjectAdminRole(String projectId, String userId);
}

package com.cimi.teams.platform.security.permission;

import com.cimi.teams.platform.security.principal.TeamsPrincipal;

/**
 * {@link TeamsPermissionEvaluator} 默认实现。
 *
 * <p>默认遵循「fail-closed（默认拒绝）」安全原则：当尚未注入 {@link ProjectAccessStrategy} 或 {@link TeamAccessStrategy}
 * 时，除 {@value TeamsPrincipal#ROLE_SUPER_ADMIN} 外均拒绝访问。后续 {@code project} 与 {@code org} 模块只需向 Spring
 * 容器注册对应策略 Bean 即可无缝接入。
 */
public class DefaultTeamsPermissionEvaluator implements TeamsPermissionEvaluator {

  private final ProjectAccessStrategy projectAccessStrategy;
  private final TeamAccessStrategy teamAccessStrategy;

  /**
   * 构造默认权限评估器。
   *
   * @param projectAccessStrategy 可选项目权限策略
   * @param teamAccessStrategy 可选团队权限策略
   */
  public DefaultTeamsPermissionEvaluator(
      ProjectAccessStrategy projectAccessStrategy, TeamAccessStrategy teamAccessStrategy) {
    this.projectAccessStrategy = projectAccessStrategy;
    this.teamAccessStrategy = teamAccessStrategy;
  }

  @Override
  public boolean hasProjectAccess(TeamsPrincipal principal, String projectId, String permission) {
    if (principal == null || projectId == null || projectId.isBlank()) {
      return false;
    }
    if (principal.hasRole(TeamsPrincipal.ROLE_SUPER_ADMIN)) {
      return true;
    }
    return projectAccessStrategy != null
        && projectAccessStrategy.hasAccess(principal, projectId, permission);
  }

  @Override
  public boolean hasTeamAccess(TeamsPrincipal principal, String teamId, String permission) {
    if (principal == null || teamId == null || teamId.isBlank()) {
      return false;
    }
    if (principal.hasRole(TeamsPrincipal.ROLE_SUPER_ADMIN)) {
      return true;
    }
    return teamAccessStrategy != null
        && teamAccessStrategy.hasAccess(principal, teamId, permission);
  }

  @Override
  public boolean hasRole(TeamsPrincipal principal, String role) {
    return principal != null && principal.hasRole(role);
  }
}

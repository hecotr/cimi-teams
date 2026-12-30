package com.cimi.teams.platform.security.permission;

import com.cimi.teams.platform.security.principal.TeamsPrincipal;

/**
 * 平台统一权限评估接口（对齐 {@code backend-java-imple.md §7} 与 {@code §12.2}）。
 *
 * <p>供 REST、MCP、gRPC 入口及应用服务共用，支持按项目、团队和平台角色进行一致的权限校验。
 */
public interface TeamsPermissionEvaluator {

  /**
   * 评估主体是否对指定项目拥有目标权限。
   *
   * @param principal 认证主体
   * @param projectId 项目 ID
   * @param permission 权限标识（如 {@code project:read}、{@code project:manage}）
   * @return 允许访问返回 {@code true}
   */
  boolean hasProjectAccess(TeamsPrincipal principal, String projectId, String permission);

  /**
   * 评估主体是否对指定团队拥有目标权限。
   *
   * @param principal 认证主体
   * @param teamId 团队 ID
   * @param permission 权限标识（如 {@code team:read}、{@code team:manage}）
   * @return 允许访问返回 {@code true}
   */
  boolean hasTeamAccess(TeamsPrincipal principal, String teamId, String permission);

  /**
   * 评估主体是否拥有指定平台角色。
   *
   * @param principal 认证主体
   * @param role 平台角色编码
   * @return 拥有该角色返回 {@code true}
   */
  boolean hasRole(TeamsPrincipal principal, String role);
}

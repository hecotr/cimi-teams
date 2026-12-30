package com.cimi.teams.platform.security.permission;

import com.cimi.teams.platform.security.principal.TeamsPrincipal;

/** 团队级访问控制策略接口，由 {@code org} 业务模块实现并注入 {@link DefaultTeamsPermissionEvaluator}。 */
@FunctionalInterface
public interface TeamAccessStrategy {

  /**
   * 判断主体是否具有指定团队的目标权限。
   *
   * @param principal 认证主体
   * @param teamId 团队 ID
   * @param permission 权限标识
   * @return 允许访问返回 {@code true}
   */
  boolean hasAccess(TeamsPrincipal principal, String teamId, String permission);
}

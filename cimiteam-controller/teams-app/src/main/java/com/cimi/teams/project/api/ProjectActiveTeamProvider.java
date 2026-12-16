package com.cimi.teams.project.api;

/**
 * 项目下团队数量查询扩展点（SPI）。
 *
 * <p>由 {@code org} 模块可选实现并注册为 Spring Bean，避免 {@code project} 模块反向依赖 {@code org}
 * 产生循环依赖。当容器未注册实现时，默认返回 {@code 0}。
 */
public interface ProjectActiveTeamProvider {

  /**
   * 统计指定项目下处于启用状态（{@code ENABLED}）的团队数量，用于归档前置门禁（PRJ-005）。
   *
   * @param projectId 项目 ID
   * @return 启用中的团队数量
   */
  long countEnabledTeams(String projectId);

  /**
   * 统计指定项目下的团队总数（用于项目列表与详情展示 {@code teamCount}）。
   *
   * @param projectId 项目 ID
   * @return 团队总数
   */
  default long countTeams(String projectId) {
    return countEnabledTeams(projectId);
  }
}

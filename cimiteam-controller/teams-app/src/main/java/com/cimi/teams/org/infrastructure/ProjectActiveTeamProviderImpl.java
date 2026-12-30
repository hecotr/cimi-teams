package com.cimi.teams.org.infrastructure;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cimi.teams.org.domain.TeamStatus;
import com.cimi.teams.project.api.ProjectActiveTeamProvider;
import org.springframework.stereotype.Component;

/**
 * 项目下团队数量查询 SPI 实现。
 *
 * <p>向 {@code project} 模块提供活跃团队计数（用于项目归档门禁 PRJ-005）与项目团队总数（用于项目列表/详情展示），避免 {@code project} 反向依赖
 * {@code org}。
 */
@Component
public class ProjectActiveTeamProviderImpl implements ProjectActiveTeamProvider {

  private final TeamMapper teamMapper;

  /**
   * 构造项目团队计数提供者。
   *
   * @param teamMapper 团队 Mapper
   */
  public ProjectActiveTeamProviderImpl(TeamMapper teamMapper) {
    this.teamMapper = teamMapper;
  }

  @Override
  public long countEnabledTeams(String projectId) {
    if (projectId == null || projectId.isBlank()) {
      return 0L;
    }
    Long count =
        teamMapper.selectCount(
            new LambdaQueryWrapper<TeamEntity>()
                .eq(TeamEntity::getProjectId, projectId)
                .isNull(TeamEntity::getDirectAgentId)
                .eq(TeamEntity::getStatus, TeamStatus.ACTIVE.name()));
    return count == null ? 0L : count;
  }

  @Override
  public long countTeams(String projectId) {
    if (projectId == null || projectId.isBlank()) {
      return 0L;
    }
    Long count =
        teamMapper.selectCount(
            new LambdaQueryWrapper<TeamEntity>()
                .eq(TeamEntity::getProjectId, projectId)
                .isNull(TeamEntity::getDirectAgentId));
    return count == null ? 0L : count;
  }
}

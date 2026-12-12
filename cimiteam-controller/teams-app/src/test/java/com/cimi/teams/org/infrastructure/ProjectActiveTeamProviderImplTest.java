package com.cimi.teams.org.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** {@link ProjectActiveTeamProviderImpl} 单元测试。 */
class ProjectActiveTeamProviderImplTest {

  private TeamMapper teamMapper;
  private ProjectActiveTeamProviderImpl provider;

  @BeforeEach
  void setUp() {
    teamMapper = mock(TeamMapper.class);
    provider = new ProjectActiveTeamProviderImpl(teamMapper);
  }

  @Test
  void returnsZeroForBlankProjectIdWithoutQueryingDb() {
    assertThat(provider.countEnabledTeams(null)).isZero();
    assertThat(provider.countEnabledTeams(" ")).isZero();
    assertThat(provider.countTeams("")).isZero();
    verify(teamMapper, never()).selectCount(any());
  }

  @Test
  void delegatesActiveAndTotalTeamCountsToMapper() {
    when(teamMapper.selectCount(any())).thenReturn(2L, 5L);
    assertThat(provider.countEnabledTeams("p1")).isEqualTo(2L);
    assertThat(provider.countTeams("p1")).isEqualTo(5L);
  }
}

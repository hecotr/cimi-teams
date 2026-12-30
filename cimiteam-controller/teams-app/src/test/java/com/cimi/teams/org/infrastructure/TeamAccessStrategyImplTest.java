package com.cimi.teams.org.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** {@link TeamAccessStrategyImpl} 团队权限策略单元测试。 */
class TeamAccessStrategyImplTest {

  private TeamMemberMapper memberMapper;
  private TeamAccessStrategyImpl strategy;
  private TeamsPrincipal principal;

  @BeforeEach
  void setUp() {
    memberMapper = mock(TeamMemberMapper.class);
    strategy = new TeamAccessStrategyImpl(memberMapper);
    principal = new TeamsPrincipal("u1", "alice", "Alice", ActorType.HUMAN, Set.of("USER"));
  }

  @Test
  void deniesNonMemberAndInvalidInputs() {
    when(memberMapper.selectOne(any())).thenReturn(null);
    assertThat(strategy.hasAccess(principal, "t1", TeamAccessStrategyImpl.PERM_READ)).isFalse();
    assertThat(strategy.hasAccess(null, "t1", TeamAccessStrategyImpl.PERM_READ)).isFalse();
    assertThat(strategy.hasAccess(principal, " ", TeamAccessStrategyImpl.PERM_READ)).isFalse();
  }

  @Test
  void enforcesRoleHierarchyAndFailClosedForUnknownPermission() {
    TeamMemberEntity observer = memberWithRole("OBSERVER");
    when(memberMapper.selectOne(any())).thenReturn(observer);
    assertThat(strategy.hasAccess(principal, "t1", TeamAccessStrategyImpl.PERM_READ)).isTrue();
    assertThat(strategy.hasAccess(principal, "t1", TeamAccessStrategyImpl.PERM_SPEAK)).isFalse();
    assertThat(strategy.hasAccess(principal, "t1", TeamAccessStrategyImpl.PERM_MANAGE)).isFalse();
    assertThat(strategy.hasAccess(principal, "t1", TeamAccessStrategyImpl.PERM_OWNER)).isFalse();

    TeamMemberEntity member = memberWithRole("MEMBER");
    when(memberMapper.selectOne(any())).thenReturn(member);
    assertThat(strategy.hasAccess(principal, "t1", TeamAccessStrategyImpl.PERM_SPEAK)).isTrue();
    assertThat(strategy.hasAccess(principal, "t1", TeamAccessStrategyImpl.PERM_MANAGE)).isFalse();

    TeamMemberEntity admin = memberWithRole("ADMIN");
    when(memberMapper.selectOne(any())).thenReturn(admin);
    assertThat(strategy.hasAccess(principal, "t1", TeamAccessStrategyImpl.PERM_MANAGE)).isTrue();
    assertThat(strategy.hasAccess(principal, "t1", TeamAccessStrategyImpl.PERM_OWNER)).isFalse();

    TeamMemberEntity owner = memberWithRole("OWNER");
    when(memberMapper.selectOne(any())).thenReturn(owner);
    assertThat(strategy.hasAccess(principal, "t1", TeamAccessStrategyImpl.PERM_OWNER)).isTrue();
    assertThat(strategy.hasAccess(principal, "t1", "team:archive")).isTrue();
    assertThat(strategy.hasAccess(principal, "t1", "unknown:perm")).isFalse();
  }

  private static TeamMemberEntity memberWithRole(String role) {
    TeamMemberEntity entity = new TeamMemberEntity();
    entity.setTeamId("t1");
    entity.setUserId("u1");
    entity.setMemberType("HUMAN");
    entity.setStatus("ACTIVE");
    entity.setTeamRole(role);
    return entity;
  }
}

package com.cimi.teams.project.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.project.domain.ProjectMemberRole;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** {@link ProjectAccessStrategyImpl} 单元测试。 */
class ProjectAccessStrategyImplTest {

  private ProjectMemberMapper memberMapper;
  private ProjectAccessStrategyImpl strategy;

  @BeforeEach
  void setUp() {
    memberMapper = mock(ProjectMemberMapper.class);
    strategy = new ProjectAccessStrategyImpl(memberMapper);
  }

  @Test
  void nonMemberIsDenied() {
    when(memberMapper.selectOne(any())).thenReturn(null);
    TeamsPrincipal user = new TeamsPrincipal("u1", "u1", "User 1", ActorType.HUMAN, Set.of("USER"));

    assertThat(strategy.hasAccess(user, "p1", ProjectAccessStrategyImpl.PERM_READ)).isFalse();
  }

  @Test
  void memberCanReadButCannotManageOrOwnerActions() {
    ProjectMemberEntity entity = member("p1", "u1", ProjectMemberRole.MEMBER);
    when(memberMapper.selectOne(any())).thenReturn(entity);
    TeamsPrincipal user = new TeamsPrincipal("u1", "u1", "User 1", ActorType.HUMAN, Set.of("USER"));

    assertThat(strategy.hasAccess(user, "p1", ProjectAccessStrategyImpl.PERM_READ)).isTrue();
    assertThat(strategy.hasAccess(user, "p1", null)).isTrue();
    assertThat(strategy.hasAccess(user, "p1", ProjectAccessStrategyImpl.PERM_MANAGE)).isFalse();
    assertThat(strategy.hasAccess(user, "p1", ProjectAccessStrategyImpl.PERM_OWNER)).isFalse();
  }

  @Test
  void adminCanReadAndManageButNotOwnerActions() {
    ProjectMemberEntity entity = member("p1", "u2", ProjectMemberRole.ADMIN);
    when(memberMapper.selectOne(any())).thenReturn(entity);
    TeamsPrincipal user = new TeamsPrincipal("u2", "u2", "User 2", ActorType.HUMAN, Set.of("USER"));

    assertThat(strategy.hasAccess(user, "p1", ProjectAccessStrategyImpl.PERM_READ)).isTrue();
    assertThat(strategy.hasAccess(user, "p1", ProjectAccessStrategyImpl.PERM_MANAGE)).isTrue();
    assertThat(strategy.hasAccess(user, "p1", "team:create")).isTrue();
    assertThat(strategy.hasAccess(user, "p1", ProjectAccessStrategyImpl.PERM_OWNER)).isFalse();
  }

  @Test
  void ownerHasAllProjectPermissionsAndUnknownPermissionIsDenied() {
    ProjectMemberEntity entity = member("p1", "u3", ProjectMemberRole.OWNER);
    when(memberMapper.selectOne(any())).thenReturn(entity);
    TeamsPrincipal user = new TeamsPrincipal("u3", "u3", "User 3", ActorType.HUMAN, Set.of("USER"));

    assertThat(strategy.hasAccess(user, "p1", ProjectAccessStrategyImpl.PERM_READ)).isTrue();
    assertThat(strategy.hasAccess(user, "p1", ProjectAccessStrategyImpl.PERM_MANAGE)).isTrue();
    assertThat(strategy.hasAccess(user, "p1", ProjectAccessStrategyImpl.PERM_OWNER)).isTrue();
    assertThat(strategy.hasAccess(user, "p1", "unknown:perm")).isFalse();
  }

  private static ProjectMemberEntity member(
      String projectId, String userId, ProjectMemberRole role) {
    ProjectMemberEntity entity = new ProjectMemberEntity();
    entity.setId("m1");
    entity.setProjectId(projectId);
    entity.setUserId(userId);
    entity.setRole(role.name());
    return entity;
  }
}

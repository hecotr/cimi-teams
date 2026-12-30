package com.cimi.teams.platform.security.permission;

import static org.assertj.core.api.Assertions.assertThat;

import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DefaultTeamsPermissionEvaluatorTest {

  @Test
  void deniesProjectAndTeamAccessByDefaultWhenNoStrategiesRegistered() {
    DefaultTeamsPermissionEvaluator evaluator = new DefaultTeamsPermissionEvaluator(null, null);
    TeamsPrincipal normalUser =
        new TeamsPrincipal("u-1", "alice", "Alice", ActorType.HUMAN, Set.of("USER"));

    assertThat(evaluator.hasProjectAccess(normalUser, "proj-1", "project:read")).isFalse();
    assertThat(evaluator.hasTeamAccess(normalUser, "team-1", "team:read")).isFalse();
    assertThat(evaluator.hasRole(normalUser, "USER")).isTrue();
    assertThat(evaluator.hasRole(normalUser, "ADMIN")).isFalse();
  }

  @Test
  void grantsAccessToSuperAdminRegardlessOfStrategies() {
    DefaultTeamsPermissionEvaluator evaluator = new DefaultTeamsPermissionEvaluator(null, null);
    TeamsPrincipal superAdmin =
        new TeamsPrincipal("u-0", "root", "Super Admin", ActorType.HUMAN, Set.of("SUPER_ADMIN"));

    assertThat(evaluator.hasProjectAccess(superAdmin, "proj-1", "project:archive")).isTrue();
    assertThat(evaluator.hasTeamAccess(superAdmin, "team-1", "team:delete")).isTrue();
  }

  @Test
  void delegatesToInjectedProjectAndTeamStrategies() {
    ProjectAccessStrategy projectStrategy =
        (principal, projectId, permission) ->
            "proj-1".equals(projectId) && "project:read".equals(permission);
    TeamAccessStrategy teamStrategy = (principal, teamId, permission) -> "team-9".equals(teamId);
    DefaultTeamsPermissionEvaluator evaluator =
        new DefaultTeamsPermissionEvaluator(projectStrategy, teamStrategy);
    TeamsPrincipal user = new TeamsPrincipal("u-2", "bob", "Bob", ActorType.HUMAN, Set.of("USER"));

    assertThat(evaluator.hasProjectAccess(user, "proj-1", "project:read")).isTrue();
    assertThat(evaluator.hasProjectAccess(user, "proj-1", "project:write")).isFalse();
    assertThat(evaluator.hasTeamAccess(user, "team-9", "team:manage")).isTrue();
    assertThat(evaluator.hasTeamAccess(user, "team-other", "team:manage")).isFalse();
    assertThat(evaluator.hasProjectAccess(null, "proj-1", "project:read")).isFalse();
  }
}

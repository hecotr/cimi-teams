package com.cimi.teams.platform.security.principal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.context.ActorType;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TeamsPrincipalTest {

  @Test
  void constructsImmutablePrincipalWithDefensiveRoleCopy() {
    Set<String> mutableRoles = new HashSet<>(Set.of("ADMIN", "USER"));
    TeamsPrincipal principal =
        new TeamsPrincipal("u-1", "zhangsan", "张三", ActorType.HUMAN, mutableRoles);

    mutableRoles.add("SUPER_ADMIN");

    assertThat(principal.roles()).containsExactlyInAnyOrder("ADMIN", "USER");
    assertThat(principal.hasRole("ADMIN")).isTrue();
    assertThat(principal.hasRole("SUPER_ADMIN")).isFalse();
    assertThat(principal.isHuman()).isTrue();
    assertThat(principal.isAgent()).isFalse();
    assertThat(principal.isSystem()).isFalse();
    assertThatThrownBy(() -> principal.roles().add("HACKER"))
        .isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void defaultsActorTypeToHumanAndEmptyRolesWhenNull() {
    TeamsPrincipal principal = new TeamsPrincipal("u-2", "lisi", "李四", null, null);

    assertThat(principal.actorType()).isEqualTo(ActorType.HUMAN);
    assertThat(principal.roles()).isEmpty();
  }

  @Test
  void rejectsBlankUserId() {
    assertThatThrownBy(() -> new TeamsPrincipal(" ", "u", "n", ActorType.HUMAN, Set.of()))
        .isInstanceOf(IllegalArgumentException.class);
  }
}

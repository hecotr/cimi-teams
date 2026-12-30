package com.cimi.teams.org.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.error.BizException;
import java.util.List;
import org.junit.jupiter.api.Test;

/** {@link TeamDomainRules} 及团队领域枚举单元测试。 */
class TeamDomainRulesTest {

  @Test
  void enumParsingSupportsCaseInsensitiveAndEnabledAlias() {
    assertThat(TeamStatus.fromCode("active")).isEqualTo(TeamStatus.ACTIVE);
    assertThat(TeamStatus.fromCode("ENABLED")).isEqualTo(TeamStatus.ACTIVE);
    assertThat(TeamStatus.fromCode("DISABLED")).isEqualTo(TeamStatus.DISABLED);
    assertThat(TeamStatus.fromCode("archived")).isEqualTo(TeamStatus.ARCHIVED);

    assertThat(TeamMemberType.fromCode("human")).isEqualTo(TeamMemberType.HUMAN);
    assertThat(TeamMemberType.fromCode("AGENT")).isEqualTo(TeamMemberType.AGENT);

    assertThat(TeamMemberStatus.fromCode("paused")).isEqualTo(TeamMemberStatus.PAUSED);
    assertThat(TeamMemberStatus.PAUSED.isPresent()).isTrue();
    assertThat(TeamMemberStatus.REMOVED.isPresent()).isFalse();

    assertThat(TeamMemberRole.fromCode("owner").isOwner()).isTrue();
    assertThat(TeamMemberRole.ADMIN.canManageTeam()).isTrue();
    assertThat(TeamMemberRole.OBSERVER.canSpeak()).isFalse();

    assertThatThrownBy(() -> TeamStatus.fromCode("UNKNOWN"))
        .isInstanceOf(BizException.class)
        .extracting("code")
        .isEqualTo("COMMON_4000");
  }

  @Test
  void nameAndDisplayNameAndRoleValidationEnforcesConstraints() {
    assertThat(TeamDomainRules.validateTeamName("  研发小组  ")).isEqualTo("研发小组");
    assertThatThrownBy(() -> TeamDomainRules.validateTeamName("  "))
        .isInstanceOf(BizException.class)
        .extracting("code")
        .isEqualTo("COMMON_4000");
    assertThatThrownBy(() -> TeamDomainRules.validateTeamName("a".repeat(65)))
        .isInstanceOf(BizException.class)
        .extracting("code")
        .isEqualTo("COMMON_4000");

    assertThat(TeamDomainRules.validateDisplayName(" 开发 A ")).isEqualTo("开发 A");
    assertThatThrownBy(() -> TeamDomainRules.validateDisplayName(""))
        .isInstanceOf(BizException.class)
        .extracting("code")
        .isEqualTo("COMMON_4000");

    assertThat(TeamDomainRules.resolveMemberRole(TeamMemberType.AGENT, null))
        .isEqualTo(TeamMemberRole.MEMBER);
    assertThatThrownBy(() -> TeamDomainRules.resolveMemberRole(TeamMemberType.AGENT, "ADMIN"))
        .isInstanceOf(BizException.class)
        .extracting("code")
        .isEqualTo("COMMON_4221");
    assertThat(TeamDomainRules.resolveMemberRole(TeamMemberType.HUMAN, "admin"))
        .isEqualTo(TeamMemberRole.ADMIN);
  }

  @Test
  void lifecycleGuardsEnforceArchivedReadOnlyAndDeleteRules() {
    assertThatThrownBy(() -> TeamDomainRules.assertNotArchived(TeamStatus.ARCHIVED))
        .isInstanceOf(BizException.class)
        .extracting("code")
        .isEqualTo("COMMON_4221");

    TeamDomainRules.assertCanDisable(TeamStatus.ACTIVE);
    assertThatThrownBy(() -> TeamDomainRules.assertCanDisable(TeamStatus.DISABLED))
        .isInstanceOf(BizException.class)
        .extracting("code")
        .isEqualTo("COMMON_4221");

    TeamDomainRules.assertCanEnable(TeamStatus.DISABLED);
    assertThatThrownBy(() -> TeamDomainRules.assertCanEnable(TeamStatus.ACTIVE))
        .isInstanceOf(BizException.class)
        .extracting("code")
        .isEqualTo("COMMON_4221");

    assertThatThrownBy(() -> TeamDomainRules.assertCanArchive(TeamStatus.ACTIVE, true))
        .isInstanceOf(BizException.class)
        .extracting("code")
        .isEqualTo("TEAM_4224");

    assertThatThrownBy(() -> TeamDomainRules.assertCanDelete(TeamStatus.ACTIVE, true))
        .isInstanceOf(BizException.class)
        .extracting("code")
        .isEqualTo("TEAM_4223");
  }

  @Test
  void memberGuardsProtectLastOwnerLeaderUniquenessAndPauseRules() {
    assertThatThrownBy(() -> TeamDomainRules.assertCanRemoveMember(TeamMemberRole.OWNER, 1))
        .isInstanceOf(BizException.class)
        .extracting("code")
        .isEqualTo("COMMON_4221");
    TeamDomainRules.assertCanRemoveMember(TeamMemberRole.OWNER, 2);

    assertThatThrownBy(
            () ->
                TeamDomainRules.assertCanChangeMemberRole(
                    TeamMemberType.HUMAN, TeamMemberRole.OWNER, TeamMemberRole.ADMIN, 1))
        .isInstanceOf(BizException.class)
        .extracting("code")
        .isEqualTo("COMMON_4221");

    assertThatThrownBy(() -> TeamDomainRules.assertCanSetLeader(TeamMemberStatus.PAUSED))
        .isInstanceOf(BizException.class)
        .extracting("code")
        .isEqualTo("COMMON_4221");

    MemberSnapshot l1 =
        new MemberSnapshot(
            "m1",
            TeamMemberType.HUMAN,
            "u1",
            null,
            "张三",
            TeamMemberRole.OWNER,
            true,
            "负责人",
            TeamMemberStatus.ACTIVE);
    MemberSnapshot l2 =
        new MemberSnapshot(
            "m2",
            TeamMemberType.AGENT,
            null,
            "agt-1",
            "开发 A",
            TeamMemberRole.MEMBER,
            true,
            "编码",
            TeamMemberStatus.ACTIVE);
    assertThatThrownBy(() -> TeamDomainRules.assertSingleLeaderInvariant(List.of(l1, l2)))
        .isInstanceOf(BizException.class)
        .extracting("code")
        .isEqualTo("COMMON_4091");

    TeamDomainRules.assertCanPauseMember(TeamMemberType.AGENT, TeamMemberStatus.ACTIVE);
    assertThatThrownBy(
            () ->
                TeamDomainRules.assertCanPauseMember(TeamMemberType.HUMAN, TeamMemberStatus.ACTIVE))
        .isInstanceOf(BizException.class)
        .extracting("code")
        .isEqualTo("COMMON_4221");
    TeamDomainRules.assertCanResumeMember(TeamMemberType.AGENT, TeamMemberStatus.PAUSED);

    assertThatThrownBy(() -> TeamDomainRules.assertVersionMatches(1, 2))
        .isInstanceOf(BizException.class)
        .extracting("code")
        .isEqualTo("COMMON_4090");
  }

  @Test
  void validateTeamConfigurationDetectsMissingHumanLeaderAndAgentResponsibility() {
    MemberSnapshot ownerHuman =
        new MemberSnapshot(
            "m1",
            TeamMemberType.HUMAN,
            "u1",
            null,
            "张三",
            TeamMemberRole.OWNER,
            false,
            "产品",
            TeamMemberStatus.ACTIVE);
    MemberSnapshot agentWithoutResp =
        new MemberSnapshot(
            "m2",
            TeamMemberType.AGENT,
            null,
            "agt-1",
            "开发 A",
            TeamMemberRole.MEMBER,
            false,
            "",
            TeamMemberStatus.ACTIVE);

    TeamValidationResult invalidResult =
        TeamDomainRules.validateTeamConfiguration(
            "collab-1", List.of(ownerHuman, agentWithoutResp));
    assertThat(invalidResult.valid()).isFalse();
    assertThat(invalidResult.issues())
        .extracting(TeamValidationIssue::code)
        .contains(TeamDomainRules.ISSUE_NO_LEADER, TeamDomainRules.ISSUE_AGENT_NO_RESPONSIBILITY);

    MemberSnapshot leaderAgent =
        new MemberSnapshot(
            "m2",
            TeamMemberType.AGENT,
            null,
            "agt-1",
            "开发 A",
            TeamMemberRole.MEMBER,
            true,
            "负责接口开发",
            TeamMemberStatus.ACTIVE);
    TeamValidationResult validResult =
        TeamDomainRules.validateTeamConfiguration("collab-1", List.of(ownerHuman, leaderAgent));
    assertThat(validResult.valid()).isTrue();
    assertThat(validResult.issues()).isEmpty();

    TeamValidationResult noHumanResult =
        TeamDomainRules.validateTeamConfiguration("collab-1", List.of(leaderAgent));
    assertThat(noHumanResult.valid()).isFalse();
    assertThat(noHumanResult.issues())
        .extracting(TeamValidationIssue::code)
        .contains(TeamDomainRules.ISSUE_NO_HUMAN_MEMBER, TeamDomainRules.ISSUE_NO_OWNER);
  }
}

package com.cimi.teams.org.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cimi.teams.iam.api.IamFacade;
import com.cimi.teams.iam.api.UserSummaryDto;
import com.cimi.teams.org.api.RemoveTeamMemberResultDto;
import com.cimi.teams.org.api.TeamArchivedEvent;
import com.cimi.teams.org.api.TeamCreatedEvent;
import com.cimi.teams.org.api.TeamMemberAddedEvent;
import com.cimi.teams.org.api.TeamMemberDto;
import com.cimi.teams.org.api.TeamMemberPausedEvent;
import com.cimi.teams.org.api.TeamMemberRemovedEvent;
import com.cimi.teams.org.api.TeamSummaryDto;
import com.cimi.teams.org.api.TeamValidationResponseDto;
import com.cimi.teams.org.api.TeamVersionDto;
import com.cimi.teams.org.infrastructure.TeamEntity;
import com.cimi.teams.org.infrastructure.TeamMapper;
import com.cimi.teams.org.infrastructure.TeamMemberEntity;
import com.cimi.teams.org.infrastructure.TeamMemberMapper;
import com.cimi.teams.org.infrastructure.TeamVersionEntity;
import com.cimi.teams.org.infrastructure.TeamVersionMapper;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.project.api.ProjectFacade;
import com.cimi.teams.project.api.ProjectMemberRemovedEvent;
import com.cimi.teams.project.api.ProjectSummaryDto;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import tools.jackson.databind.json.JsonMapper;

/** {@link OrgApplicationService} 全用例与 {@code OrgFacade} 单元测试。 */
class OrgApplicationServiceTest {

  private TeamMapper teamMapper;
  private TeamMemberMapper memberMapper;
  private TeamVersionMapper versionMapper;
  private ProjectFacade projectFacade;
  private IamFacade iamFacade;
  private ApplicationEventPublisher eventPublisher;
  private OrgApplicationService service;

  @BeforeEach
  void setUp() {
    teamMapper = mock(TeamMapper.class);
    memberMapper = mock(TeamMemberMapper.class);
    versionMapper = mock(TeamVersionMapper.class);
    projectFacade = mock(ProjectFacade.class);
    iamFacade = mock(IamFacade.class);
    eventPublisher = mock(ApplicationEventPublisher.class);
    service =
        new OrgApplicationService(
            teamMapper,
            memberMapper,
            versionMapper,
            projectFacade,
            iamFacade,
            eventPublisher,
            JsonMapper.builder().build());
  }

  @Test
  void createTeamCreatesTeamOwnerMemberInitialVersionAndPublishesEvent() {
    when(projectFacade.requireActiveProject("p1")).thenReturn(sampleProject("p1"));
    when(projectFacade.hasProjectAdminRole("p1", "u1")).thenReturn(true);
    when(iamFacade.requireActiveUser("u1")).thenReturn(sampleUser("u1", "alice", "张三"));
    when(teamMapper.selectCount(any())).thenReturn(0L);

    TeamSummaryDto created =
        service.createTeam(
            "u1", false, new CreateTeamCommand("p1", "接口改造小组", "一期核心团队", "rocket", null));

    assertThat(created.projectId()).isEqualTo("p1");
    assertThat(created.name()).isEqualTo("接口改造小组");
    assertThat(created.status()).isEqualTo("ACTIVE");
    assertThat(created.ownerUserId()).isEqualTo("u1");
    assertThat(created.currentVersionId()).isNotBlank();
    assertThat(created.memberCount()).isEqualTo(1L);

    verify(teamMapper).insert(any(TeamEntity.class));
    verify(memberMapper).insert(any(TeamMemberEntity.class));

    ArgumentCaptor<TeamVersionEntity> versionCaptor =
        ArgumentCaptor.forClass(TeamVersionEntity.class);
    verify(versionMapper).insert(versionCaptor.capture());
    assertThat(versionCaptor.getValue().getVersionNo()).isEqualTo(1);
    assertThat(versionCaptor.getValue().getConfirmedAt()).isNotNull();
    assertThat(versionCaptor.getValue().getSnapshot()).contains("接口改造小组");

    ArgumentCaptor<Object> eventCaptor = ArgumentCaptor.forClass(Object.class);
    verify(eventPublisher).publishEvent(eventCaptor.capture());
    assertThat(eventCaptor.getValue()).isInstanceOf(TeamCreatedEvent.class);
  }

  @Test
  void personalTeamsRejectNonMembersAndChangesToTheirAudience() {
    TeamEntity personal = sampleTeam("direct", "p1", "ACTIVE", false);
    personal.setDirectAgentId("bot");
    personal.setOwnerUserId("u1");
    when(projectFacade.isProjectMember("p1", "u1")).thenReturn(true);
    when(projectFacade.isProjectMember("p1", "u2")).thenReturn(true);
    when(teamMapper.selectById("direct")).thenReturn(personal);
    var owner = sampleHumanMember("m1", "direct", "u1", "张三", "OWNER", false);
    when(memberMapper.selectOne(any())).thenReturn(owner);
    when(memberMapper.selectList(any())).thenReturn(List.of(owner));
    var human = new AddTeamMemberItem("HUMAN", "u2", null, "张四", null, null);
    assertThatThrownBy(() -> service.addMembers("direct", "u1", false, List.of(human)))
        .isInstanceOf(BizException.class)
        .extracting("code")
        .isEqualTo("COMMON_4030");
    assertThatThrownBy(() -> service.listMembers("direct", "u2", true, null, null))
        .isInstanceOf(BizException.class)
        .extracting("code")
        .isEqualTo("COMMON_4030");
    assertThatThrownBy(() -> service.personalTeam("outsider", "p1", "bot", "助手"))
        .isInstanceOf(BizException.class)
        .extracting("code")
        .isEqualTo("COMMON_4030");
  }

  @Test
  void createTeamRejectsNonProjectAdminOrDuplicateName() {
    when(projectFacade.requireActiveProject("p1")).thenReturn(sampleProject("p1"));
    when(projectFacade.hasProjectAdminRole("p1", "u2")).thenReturn(false);

    assertThatThrownBy(
            () ->
                service.createTeam(
                    "u2", false, new CreateTeamCommand("p1", "小组A", null, null, null)))
        .isInstanceOf(BizException.class)
        .extracting("code")
        .isEqualTo("COMMON_4030");

    when(projectFacade.hasProjectAdminRole("p1", "u1")).thenReturn(true);
    when(iamFacade.requireActiveUser("u1")).thenReturn(sampleUser("u1", "alice", "张三"));
    when(teamMapper.selectCount(any())).thenReturn(1L);

    assertThatThrownBy(
            () ->
                service.createTeam(
                    "u1", false, new CreateTeamCommand("p1", "小组A", null, null, null)))
        .isInstanceOf(BizException.class)
        .extracting("code")
        .isEqualTo("COMMON_4091");
  }

  @Test
  void disableEnableArchiveAndDeleteLifecycleWork() {
    TeamEntity activeTeam = sampleTeam("t1", "p1", "ACTIVE", false);
    TeamMemberEntity owner = sampleHumanMember("m1", "t1", "u1", "张三", "OWNER", false);

    when(teamMapper.selectById("t1")).thenReturn(activeTeam);
    when(memberMapper.selectOne(any())).thenReturn(owner);
    when(teamMapper.update(isNull(), any())).thenReturn(1);
    when(memberMapper.selectCount(any())).thenReturn(1L);

    TeamSummaryDto disabled = service.disableTeam("t1", "u1", false);
    assertThat(disabled.status()).isEqualTo("DISABLED");

    TeamSummaryDto reEnabled = service.enableTeam("t1", "u1", false);
    assertThat(reEnabled.status()).isEqualTo("ACTIVE");

    TeamSummaryDto archived = service.archiveTeam("t1", "u1", false);
    assertThat(archived.status()).isEqualTo("ARCHIVED");
    assertThat(archived.archivedAt()).isNotNull();
    verify(eventPublisher).publishEvent(any(TeamArchivedEvent.class));

    TeamEntity ranTeam = sampleTeam("t2", "p1", "ACTIVE", true);
    when(teamMapper.selectById("t2")).thenReturn(ranTeam);
    assertThatThrownBy(() -> service.deleteTeam("t2", "u1", false))
        .isInstanceOf(BizException.class)
        .extracting("code")
        .isEqualTo("TEAM_4223");
  }

  @Test
  void addMembersValidatesProjectMembershipAndPublishesEvents() {
    TeamEntity team = sampleTeam("t1", "p1", "ACTIVE", false);
    TeamMemberEntity owner = sampleHumanMember("m1", "t1", "u1", "张三", "OWNER", false);

    when(teamMapper.selectById("t1")).thenReturn(team);
    when(memberMapper.selectOne(any())).thenReturn(owner);
    when(memberMapper.selectList(any())).thenReturn(List.of(owner));
    when(iamFacade.requireActiveUser("u2")).thenReturn(sampleUser("u2", "bob", "李四"));
    when(projectFacade.isProjectMember("p1", "u2")).thenReturn(true);

    List<TeamMemberDto> added =
        service.addMembers(
            "t1",
            "u1",
            false,
            List.of(
                new AddTeamMemberItem("HUMAN", "u2", null, null, "ADMIN", "需求评审"),
                new AddTeamMemberItem("AGENT", null, "agt-java", "开发 A", null, "后端开发")));

    assertThat(added).hasSize(2);
    assertThat(added.get(0).displayName()).isEqualTo("李四");
    assertThat(added.get(0).teamRole()).isEqualTo("ADMIN");
    assertThat(added.get(1).memberType()).isEqualTo("AGENT");
    assertThat(added.get(1).teamRole()).isEqualTo("MEMBER");

    verify(eventPublisher, org.mockito.Mockito.times(2))
        .publishEvent(any(TeamMemberAddedEvent.class));

    when(iamFacade.requireActiveUser("u3")).thenReturn(sampleUser("u3", "carol", "王五"));
    when(projectFacade.isProjectMember("p1", "u3")).thenReturn(false);
    assertThatThrownBy(
            () ->
                service.addMembers(
                    "t1",
                    "u1",
                    false,
                    List.of(new AddTeamMemberItem("HUMAN", "u3", null, null, "MEMBER", null))))
        .isInstanceOf(BizException.class)
        .extracting("code")
        .isEqualTo("PRJ_4222");
  }

  @Test
  void setLeaderPauseResumeAndRemoveMemberPublishExpectedEvents() {
    TeamEntity team = sampleTeam("t1", "p1", "ACTIVE", false);
    TeamMemberEntity owner = sampleHumanMember("m1", "t1", "u1", "张三", "OWNER", true);
    TeamMemberEntity agent = sampleAgentMember("m2", "t1", "agt-1", "开发 A", false, "ACTIVE");

    when(teamMapper.selectById("t1")).thenReturn(team);
    when(memberMapper.selectOne(any())).thenReturn(owner, agent);
    when(memberMapper.selectList(any())).thenReturn(List.of(owner));
    when(memberMapper.update(isNull(), any())).thenReturn(1);

    TeamMemberDto newLeader = service.setLeader("t1", "m2", "u1", false);
    assertThat(newLeader.leader()).isTrue();

    when(memberMapper.selectOne(any())).thenReturn(owner, agent);
    TeamMemberDto paused = service.pauseMember("t1", "m2", "u1", false, "维护中");
    assertThat(paused.status()).isEqualTo("PAUSED");

    agent.setStatus("PAUSED");
    when(memberMapper.selectOne(any())).thenReturn(owner, agent);
    TeamMemberDto resumed = service.resumeMember("t1", "m2", "u1", false, "恢复运行");
    assertThat(resumed.status()).isEqualTo("ACTIVE");

    verify(eventPublisher, org.mockito.Mockito.times(2))
        .publishEvent(any(TeamMemberPausedEvent.class));

    when(memberMapper.selectOne(any())).thenReturn(owner, agent);
    RemoveTeamMemberResultDto removed = service.removeMember("t1", "m2", "u1", false);
    assertThat(removed.removed()).isTrue();
    verify(eventPublisher).publishEvent(any(TeamMemberRemovedEvent.class));
  }

  @Test
  void validateAndCreateVersionEnforceConfigurationRules() {
    TeamEntity team = sampleTeam("t1", "p1", "ACTIVE", false);
    TeamMemberEntity owner = sampleHumanMember("m1", "t1", "u1", "张三", "OWNER", false);
    TeamMemberEntity agentNoLeader =
        sampleAgentMember("m2", "t1", "agt-1", "开发 A", false, "ACTIVE");

    when(teamMapper.selectById("t1")).thenReturn(team);
    when(memberMapper.selectOne(any())).thenReturn(owner);
    when(memberMapper.selectList(any())).thenReturn(List.of(owner, agentNoLeader));

    TeamValidationResponseDto invalidResp = service.validateTeam("t1", "u1", false);
    assertThat(invalidResp.valid()).isFalse();

    assertThatThrownBy(
            () -> service.createVersion("t1", "u1", false, new CreateTeamVersionCommand("v2", 0)))
        .isInstanceOf(BizException.class)
        .extracting("code")
        .isEqualTo("TEAM_4221");

    agentNoLeader.setLeader(true);
    agentNoLeader.setResponsibility("负责后端开发");
    TeamVersionEntity latest = new TeamVersionEntity();
    latest.setId("v1");
    latest.setTeamId("t1");
    latest.setVersionNo(1);
    when(versionMapper.selectOne(any())).thenReturn(latest);
    when(teamMapper.update(isNull(), any())).thenReturn(1);

    TeamVersionDto v2 =
        service.createVersion("t1", "u1", false, new CreateTeamVersionCommand("添加开发 Agent", 0));
    assertThat(v2.versionNo()).isEqualTo(2);
    assertThat(v2.confirmed()).isTrue();
    assertThat(v2.confirmedAt()).isNotNull();
  }

  @Test
  void onProjectMemberRemovedCascadesRemovalAcrossProjectTeams() {
    TeamEntity team = sampleTeam("t1", "p1", "ACTIVE", false);
    TeamMemberEntity human = sampleHumanMember("m2", "t1", "u2", "李四", "MEMBER", false);
    when(teamMapper.selectList(any())).thenReturn(List.of(team));
    when(memberMapper.selectOne(any())).thenReturn(human);

    service.onProjectMemberRemoved(ProjectMemberRemovedEvent.of("p1", "u2", "u1"));

    verify(memberMapper).update(isNull(), any());
    verify(eventPublisher).publishEvent(any(TeamMemberRemovedEvent.class));
  }

  @Test
  void orgFacadeMethodsReturnExpectedResults() {
    TeamEntity activeTeam = sampleTeam("t1", "p1", "ACTIVE", false);
    TeamEntity disabledTeam = sampleTeam("t2", "p1", "DISABLED", false);
    TeamMemberEntity leader = sampleAgentMember("m2", "t1", "agt-1", "开发 A", true, "ACTIVE");

    when(teamMapper.selectById("t1")).thenReturn(activeTeam);
    when(teamMapper.selectById("t2")).thenReturn(disabledTeam);
    when(memberMapper.selectCount(any())).thenReturn(2L);
    when(memberMapper.selectList(any())).thenReturn(List.of(leader));
    when(memberMapper.selectOne(any())).thenReturn(leader);

    assertThat(service.findTeamById("t1")).isPresent();
    assertThat(service.requireActiveTeam("t1").id()).isEqualTo("t1");
    assertThatThrownBy(() -> service.requireActiveTeam("t2"))
        .isInstanceOf(BizException.class)
        .extracting("code")
        .isEqualTo("TEAM_4222");
    assertThat(service.listActiveMembers("t1")).hasSize(1);
    assertThat(service.findLeaderMember("t1")).isPresent();
    assertThat(service.isTeamMember("t1", "u1")).isTrue();
    assertThat(service.findMemberById("t1", "m2")).isPresent();
    assertThat(service.findHumanMember("t1", "u1")).isPresent();
  }

  private static ProjectSummaryDto sampleProject(String projectId) {
    LocalDateTime now = LocalDateTime.now();
    return new ProjectSummaryDto(
        projectId, "PRJ-1", "测试项目", "说明", "u1", "ACTIVE", "OWNER", 0L, null, null, now, now, 0);
  }

  private static UserSummaryDto sampleUser(String id, String username, String displayName) {
    return new UserSummaryDto(id, username, displayName, null, null, null, "研发部", "ACTIVE");
  }

  private static TeamEntity sampleTeam(String id, String projectId, String status, boolean hasRun) {
    TeamEntity team = new TeamEntity();
    team.setId(id);
    team.setProjectId(projectId);
    team.setName("测试团队");
    team.setStatus(status);
    team.setOwnerUserId("u1");
    team.setCollabDefinitionId(OrgApplicationService.DEFAULT_COLLAB_DEFINITION_ID);
    team.setHasRun(hasRun);
    team.setVersion(0);
    return team;
  }

  private static TeamMemberEntity sampleHumanMember(
      String id, String teamId, String userId, String displayName, String role, boolean leader) {
    TeamMemberEntity member = new TeamMemberEntity();
    member.setId(id);
    member.setTeamId(teamId);
    member.setMemberType("HUMAN");
    member.setUserId(userId);
    member.setDisplayName(displayName);
    member.setTeamRole(role);
    member.setLeader(leader);
    member.setStatus("ACTIVE");
    member.setVersion(0);
    return member;
  }

  private static TeamMemberEntity sampleAgentMember(
      String id,
      String teamId,
      String agentDefId,
      String displayName,
      boolean leader,
      String status) {
    TeamMemberEntity member = new TeamMemberEntity();
    member.setId(id);
    member.setTeamId(teamId);
    member.setMemberType("AGENT");
    member.setAgentDefinitionId(agentDefId);
    member.setDisplayName(displayName);
    member.setTeamRole("MEMBER");
    member.setLeader(leader);
    member.setStatus(status);
    member.setVersion(0);
    return member;
  }
}

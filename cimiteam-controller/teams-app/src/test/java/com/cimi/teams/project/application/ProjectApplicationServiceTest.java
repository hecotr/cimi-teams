package com.cimi.teams.project.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import com.cimi.teams.project.api.ProjectActiveTeamProvider;
import com.cimi.teams.project.api.ProjectArchivedEvent;
import com.cimi.teams.project.api.ProjectMemberDto;
import com.cimi.teams.project.api.ProjectMemberRemovedEvent;
import com.cimi.teams.project.api.ProjectSummaryDto;
import com.cimi.teams.project.domain.ProjectMemberRole;
import com.cimi.teams.project.domain.ProjectStatus;
import com.cimi.teams.project.infrastructure.ProjectEntity;
import com.cimi.teams.project.infrastructure.ProjectMapper;
import com.cimi.teams.project.infrastructure.ProjectMemberEntity;
import com.cimi.teams.project.infrastructure.ProjectMemberMapper;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

/** {@link ProjectApplicationService} 单元测试，覆盖 PRJ-001 ~ PRJ-008 全用例与边界条件。 */
class ProjectApplicationServiceTest {

  private ProjectMapper projectMapper;
  private ProjectMemberMapper memberMapper;
  private ApplicationEventPublisher eventPublisher;
  private ProjectActiveTeamProvider activeTeamProvider;
  private ProjectApplicationService service;

  @BeforeEach
  void setUp() {
    projectMapper = mock(ProjectMapper.class);
    memberMapper = mock(ProjectMemberMapper.class);
    eventPublisher = mock(ApplicationEventPublisher.class);
    activeTeamProvider = mock(ProjectActiveTeamProvider.class);
    service =
        new ProjectApplicationService(
            projectMapper, memberMapper, eventPublisher, activeTeamProvider);
  }

  @Test
  void createProjectCreatesEntityAndAddsCreatorAsOwner() {
    when(projectMapper.selectCount(any())).thenReturn(0L);
    when(projectMapper.insert(any(ProjectEntity.class))).thenReturn(1);
    when(memberMapper.insert(any(ProjectMemberEntity.class))).thenReturn(1);

    ProjectSummaryDto result =
        service.createProject(
            "user-1", new CreateProjectCommand("conn-auth", "连接器授权改造", "项目描述", null));

    assertThat(result.id()).hasSize(32);
    assertThat(result.code()).isEqualTo("CONN-AUTH");
    assertThat(result.name()).isEqualTo("连接器授权改造");
    assertThat(result.ownerUserId()).isEqualTo("user-1");
    assertThat(result.status()).isEqualTo(ProjectStatus.ACTIVE.name());
    assertThat(result.myRole()).isEqualTo(ProjectMemberRole.OWNER.name());

    ArgumentCaptor<ProjectMemberEntity> memberCaptor =
        ArgumentCaptor.forClass(ProjectMemberEntity.class);
    verify(memberMapper).insert(memberCaptor.capture());
    assertThat(memberCaptor.getValue().getUserId()).isEqualTo("user-1");
    assertThat(memberCaptor.getValue().getRole()).isEqualTo(ProjectMemberRole.OWNER.name());
    assertThat(memberCaptor.getValue().getProjectId()).isEqualTo(result.id());
  }

  @Test
  void createProjectRejectsDuplicateCode() {
    when(projectMapper.selectCount(any())).thenReturn(1L);

    assertThatThrownBy(
            () ->
                service.createProject(
                    "user-1", new CreateProjectCommand("CONN-AUTH", "连接器授权改造", null, null)))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4091);

    verify(projectMapper, never()).insert(any(ProjectEntity.class));
  }

  @Test
  void listMyProjectsReturnsProjectsWithUserRoleAndTeamCount() {
    ProjectMemberEntity m1 = memberEntity("m1", "p1", "user-1", ProjectMemberRole.OWNER);
    ProjectEntity p1 = projectEntity("p1", "CONN-AUTH", "连接器改造", ProjectStatus.ACTIVE, 1);
    when(memberMapper.selectList(any())).thenReturn(List.of(m1));
    when(projectMapper.selectList(any())).thenReturn(List.of(p1));
    when(activeTeamProvider.countTeams("p1")).thenReturn(3L);

    List<ProjectSummaryDto> results =
        service.listMyProjects("user-1", new ProjectListQuery("ACTIVE", "连接器"));

    assertThat(results).hasSize(1);
    assertThat(results.get(0).id()).isEqualTo("p1");
    assertThat(results.get(0).myRole()).isEqualTo("OWNER");
    assertThat(results.get(0).teamCount()).isEqualTo(3L);
  }

  @Test
  void updateProjectRejectsArchivedProject() {
    ProjectEntity archived = projectEntity("p1", "PRJ-1", "旧项目", ProjectStatus.ARCHIVED, 2);
    ProjectMemberEntity owner = memberEntity("m1", "p1", "user-1", ProjectMemberRole.OWNER);
    when(projectMapper.selectById("p1")).thenReturn(archived);
    when(memberMapper.selectOne(any())).thenReturn(owner);

    assertThatThrownBy(
            () ->
                service.updateProject(
                    "p1", "user-1", false, new UpdateProjectCommand("新名称", "新描述", 2)))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4221);
  }

  @Test
  void updateProjectRejectsMemberWithoutAdminRole() {
    ProjectEntity active = projectEntity("p1", "PRJ-1", "旧项目", ProjectStatus.ACTIVE, 1);
    ProjectMemberEntity member = memberEntity("m1", "p1", "user-2", ProjectMemberRole.MEMBER);
    when(projectMapper.selectById("p1")).thenReturn(active);
    when(memberMapper.selectOne(any())).thenReturn(member);

    assertThatThrownBy(
            () ->
                service.updateProject(
                    "p1", "user-2", false, new UpdateProjectCommand("新名称", null, 1)))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4030);
  }

  @Test
  void updateProjectSucceedsForAdminWithMatchingVersion() {
    ProjectEntity active = projectEntity("p1", "PRJ-1", "旧项目", ProjectStatus.ACTIVE, 1);
    ProjectMemberEntity admin = memberEntity("m1", "p1", "user-2", ProjectMemberRole.ADMIN);
    when(projectMapper.selectById("p1")).thenReturn(active);
    when(memberMapper.selectOne(any())).thenReturn(admin);
    when(projectMapper.updateById(any(ProjectEntity.class))).thenReturn(1);

    ProjectSummaryDto updated =
        service.updateProject("p1", "user-2", false, new UpdateProjectCommand("新项目名", "更新描述", 1));

    assertThat(updated.name()).isEqualTo("新项目名");
    assertThat(updated.description()).isEqualTo("更新描述");
    verify(projectMapper).updateById(any(ProjectEntity.class));
  }

  @Test
  void discoveryIsPrivateByDefaultAndOnlyExplicitlyClosingItCancelsPendingRequests() {
    var active = projectEntity("p1", "PRJ-1", "测试空间", ProjectStatus.ACTIVE, 1);
    when(projectMapper.selectById("p1")).thenReturn(active);
    when(memberMapper.selectOne(any()))
        .thenReturn(memberEntity("m", "p1", "user-2", ProjectMemberRole.ADMIN));
    when(projectMapper.updateById(any(ProjectEntity.class))).thenReturn(1);
    assertThat(active.isDiscoverable()).isFalse();
    assertThat(
            service
                .updateProject("p1", "user-2", false, new UpdateProjectCommand(null, null, 1, true))
                .discoverable())
        .isTrue();
    assertThat(
            service
                .updateProject("p1", "user-2", false, new UpdateProjectCommand(null, "更新说明", 1))
                .discoverable())
        .isTrue();
    assertThat(
            service
                .updateProject(
                    "p1", "user-2", false, new UpdateProjectCommand(null, null, 1, false))
                .discoverable())
        .isFalse();
    verify(projectMapper).cancelRequests("p1", null, "user-2");
  }

  @Test
  void disabledWorkspaceStopsWritesUntilManagerEnablesIt() {
    var workspace = projectEntity("p1", "PRJ-1", "示例", ProjectStatus.ACTIVE, 2);
    var owner = memberEntity("m1", "p1", "user-1", ProjectMemberRole.OWNER);
    when(projectMapper.selectById("p1")).thenReturn(workspace);
    when(memberMapper.selectOne(any())).thenReturn(owner);
    when(projectMapper.updateById(any(ProjectEntity.class))).thenReturn(1);
    assertThat(service.setEnabled("p1", "user-1", 2, false).status()).isEqualTo("DISABLED");
    assertThatThrownBy(() -> service.requireActiveProject("p1")).isInstanceOf(BizException.class);
    assertThat(service.setEnabled("p1", "user-1", 2, true).status()).isEqualTo("ACTIVE");
  }

  @Test
  void transferOwnerUpdatesProjectAndBothRoles() {
    var workspace = projectEntity("p1", "PRJ-1", "示例", ProjectStatus.ACTIVE, 2);
    var owner = memberEntity("m1", "p1", "user-1", ProjectMemberRole.OWNER);
    var successor = memberEntity("m2", "p1", "user-2", ProjectMemberRole.MEMBER);
    when(projectMapper.selectById("p1")).thenReturn(workspace);
    when(memberMapper.selectOne(any())).thenReturn(owner, successor);
    when(projectMapper.updateById(any(ProjectEntity.class))).thenReturn(1);
    when(memberMapper.updateById(any(ProjectMemberEntity.class))).thenReturn(1);
    var transfer = service.transferOwner("p1", "user-1", "user-2", 2);
    assertThat(transfer.ownerUserId()).isEqualTo("user-2");
    assertThat(transfer.myRole()).isEqualTo("ADMIN");
    assertThat(successor.getRole()).isEqualTo("OWNER");
  }

  @Test
  void archiveProjectPublishesEventWhenNoActiveTeams() {
    ProjectEntity active = projectEntity("p1", "PRJ-1", "测试项目", ProjectStatus.ACTIVE, 1);
    ProjectMemberEntity owner = memberEntity("m1", "p1", "user-1", ProjectMemberRole.OWNER);
    when(projectMapper.selectById("p1")).thenReturn(active);
    when(memberMapper.selectOne(any())).thenReturn(owner);
    when(activeTeamProvider.countEnabledTeams("p1")).thenReturn(0L);
    when(projectMapper.updateById(any(ProjectEntity.class))).thenReturn(1);

    ProjectSummaryDto archived = service.archiveProject("p1", "user-1", false);

    assertThat(archived.status()).isEqualTo(ProjectStatus.ARCHIVED.name());
    assertThat(archived.archivedAt()).isNotNull();

    ArgumentCaptor<ProjectArchivedEvent> eventCaptor =
        ArgumentCaptor.forClass(ProjectArchivedEvent.class);
    verify(eventPublisher).publishEvent(eventCaptor.capture());
    assertThat(eventCaptor.getValue().projectId()).isEqualTo("p1");
    assertThat(eventCaptor.getValue().projectCode()).isEqualTo("PRJ-1");
    assertThat(eventCaptor.getValue().operatorUserId()).isEqualTo("user-1");
    assertThat(eventCaptor.getValue().eventType()).isEqualTo("project.archived");
  }

  @Test
  void archiveProjectFailsWhenEnabledTeamsExist() {
    ProjectEntity active = projectEntity("p1", "PRJ-1", "测试项目", ProjectStatus.ACTIVE, 1);
    ProjectMemberEntity owner = memberEntity("m1", "p1", "user-1", ProjectMemberRole.OWNER);
    when(projectMapper.selectById("p1")).thenReturn(active);
    when(memberMapper.selectOne(any())).thenReturn(owner);
    when(activeTeamProvider.countEnabledTeams("p1")).thenReturn(2L);

    assertThatThrownBy(() -> service.archiveProject("p1", "user-1", false))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(TeamsErrorCode.PRJ_4221);

    verify(eventPublisher, never()).publishEvent(any());
  }

  @Test
  void unarchiveProjectRestoresActiveStatus() {
    ProjectEntity archived = projectEntity("p1", "PRJ-1", "测试项目", ProjectStatus.ARCHIVED, 2);
    archived.setArchivedAt(LocalDateTime.now());
    ProjectMemberEntity owner = memberEntity("m1", "p1", "user-1", ProjectMemberRole.OWNER);
    when(projectMapper.selectById("p1")).thenReturn(archived);
    when(memberMapper.selectOne(any())).thenReturn(owner);
    when(projectMapper.update(any(), any())).thenReturn(1);

    ProjectSummaryDto restored = service.unarchiveProject("p1", "user-1", false);

    assertThat(restored.status()).isEqualTo(ProjectStatus.ACTIVE.name());
    assertThat(restored.archivedAt()).isNull();
    assertThat(restored.version()).isEqualTo(3);
  }

  @Test
  void addMembersRejectsDuplicateExistingMember() {
    ProjectEntity active = projectEntity("p1", "PRJ-1", "测试项目", ProjectStatus.ACTIVE, 0);
    ProjectMemberEntity owner = memberEntity("m1", "p1", "user-1", ProjectMemberRole.OWNER);
    when(projectMapper.selectById("p1")).thenReturn(active);
    when(memberMapper.selectOne(any())).thenReturn(owner);
    when(memberMapper.selectCount(any())).thenReturn(1L);

    assertThatThrownBy(
            () ->
                service.addMembers(
                    "p1", "user-1", false, List.of(new AddProjectMemberItem("user-2", "MEMBER"))))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4091);

    verify(memberMapper, never()).insert(any(ProjectMemberEntity.class));
  }

  @Test
  void addMembersInsertsNewMembersSuccessfully() {
    ProjectEntity active = projectEntity("p1", "PRJ-1", "测试项目", ProjectStatus.ACTIVE, 0);
    ProjectMemberEntity owner = memberEntity("m1", "p1", "user-1", ProjectMemberRole.OWNER);
    when(projectMapper.selectById("p1")).thenReturn(active);
    when(memberMapper.selectOne(any())).thenReturn(owner);
    when(memberMapper.selectCount(any())).thenReturn(0L);
    when(memberMapper.insert(any(ProjectMemberEntity.class))).thenReturn(1);

    List<ProjectMemberDto> added =
        service.addMembers(
            "p1",
            "user-1",
            false,
            List.of(
                new AddProjectMemberItem("user-2", "MEMBER"),
                new AddProjectMemberItem("user-3", "ADMIN")));

    assertThat(added).hasSize(2);
    assertThat(added.get(0).userId()).isEqualTo("user-2");
    assertThat(added.get(0).role()).isEqualTo("MEMBER");
    assertThat(added.get(1).role()).isEqualTo("ADMIN");
  }

  @Test
  void removeMemberBlocksRemovingLastOwner() {
    ProjectEntity active = projectEntity("p1", "PRJ-1", "测试项目", ProjectStatus.ACTIVE, 0);
    ProjectMemberEntity owner = memberEntity("m1", "p1", "user-1", ProjectMemberRole.OWNER);
    when(projectMapper.selectById("p1")).thenReturn(active);
    when(memberMapper.selectOne(any())).thenReturn(owner, owner);
    when(memberMapper.selectCount(any())).thenReturn(1L);

    assertThatThrownBy(() -> service.removeMember("p1", "user-1", "user-1", false))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4221);

    verify(memberMapper, never()).deleteById(any(String.class));
    verify(eventPublisher, never()).publishEvent(any());
  }

  @Test
  void removeMemberDeletesMemberAndPublishesEvent() {
    ProjectEntity active = projectEntity("p1", "PRJ-1", "测试项目", ProjectStatus.ACTIVE, 0);
    ProjectMemberEntity owner = memberEntity("m1", "p1", "user-1", ProjectMemberRole.OWNER);
    ProjectMemberEntity target = memberEntity("m2", "p1", "user-2", ProjectMemberRole.MEMBER);
    when(projectMapper.selectById("p1")).thenReturn(active);
    when(memberMapper.selectOne(any())).thenReturn(owner, target);
    when(memberMapper.deleteById("m2")).thenReturn(1);

    service.removeMember("p1", "user-2", "user-1", false);

    verify(memberMapper).deleteById("m2");
    ArgumentCaptor<ProjectMemberRemovedEvent> eventCaptor =
        ArgumentCaptor.forClass(ProjectMemberRemovedEvent.class);
    verify(eventPublisher).publishEvent(eventCaptor.capture());
    assertThat(eventCaptor.getValue().projectId()).isEqualTo("p1");
    assertThat(eventCaptor.getValue().removedUserId()).isEqualTo("user-2");
    assertThat(eventCaptor.getValue().operatorUserId()).isEqualTo("user-1");
  }

  @Test
  void updateMemberRoleBlocksDemotingLastOwner() {
    ProjectEntity active = projectEntity("p1", "PRJ-1", "测试项目", ProjectStatus.ACTIVE, 0);
    ProjectMemberEntity owner = memberEntity("m1", "p1", "user-1", ProjectMemberRole.OWNER);
    when(projectMapper.selectById("p1")).thenReturn(active);
    when(memberMapper.selectOne(any())).thenReturn(owner, owner);
    when(memberMapper.selectCount(any())).thenReturn(1L);

    assertThatThrownBy(() -> service.updateMemberRole("p1", "user-1", "ADMIN", "user-1", false))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4221);
  }

  @Test
  void facadeMethodsWorkCorrectly() {
    ProjectEntity active = projectEntity("p1", "PRJ-1", "活跃项目", ProjectStatus.ACTIVE, 0);
    ProjectEntity archived = projectEntity("p2", "PRJ-2", "归档项目", ProjectStatus.ARCHIVED, 0);
    when(projectMapper.selectById("p1")).thenReturn(active);
    when(projectMapper.selectById("p2")).thenReturn(archived);
    when(projectMapper.selectById("missing")).thenReturn(null);
    when(memberMapper.selectOne(any()))
        .thenReturn(memberEntity("m1", "p1", "u-admin", ProjectMemberRole.ADMIN))
        .thenReturn(memberEntity("m2", "p1", "u-member", ProjectMemberRole.MEMBER))
        .thenReturn(null);

    Optional<ProjectSummaryDto> found = service.findById("p1");
    assertThat(found).isPresent();
    assertThat(service.findById("missing")).isEmpty();

    assertThat(service.requireActiveProject("p1").id()).isEqualTo("p1");
    assertThatThrownBy(() -> service.requireActiveProject("p2"))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4221);
    assertThatThrownBy(() -> service.requireActiveProject("missing"))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4040);

    assertThat(service.hasProjectAdminRole("p1", "u-admin")).isTrue();
    assertThat(service.isProjectMember("p1", "u-member")).isTrue();
    assertThat(service.isProjectMember("p1", "u-other")).isFalse();
  }

  private static ProjectEntity projectEntity(
      String id, String code, String name, ProjectStatus status, int version) {
    ProjectEntity entity = new ProjectEntity();
    entity.setId(id);
    entity.setCode(code);
    entity.setName(name);
    entity.setOwnerUserId("user-1");
    entity.setStatus(status.name());
    entity.setVersion(version);
    entity.setCreateTime(LocalDateTime.now());
    entity.setUpdateTime(LocalDateTime.now());
    return entity;
  }

  private static ProjectMemberEntity memberEntity(
      String id, String projectId, String userId, ProjectMemberRole role) {
    ProjectMemberEntity entity = new ProjectMemberEntity();
    entity.setId(id);
    entity.setProjectId(projectId);
    entity.setUserId(userId);
    entity.setRole(role.name());
    entity.setJoinedAt(LocalDateTime.now());
    return entity;
  }
}

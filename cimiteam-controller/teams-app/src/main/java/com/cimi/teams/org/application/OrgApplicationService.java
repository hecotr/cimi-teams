package com.cimi.teams.org.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.cimi.teams.iam.api.IamFacade;
import com.cimi.teams.iam.api.UserSummaryDto;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.RemoveTeamMemberResultDto;
import com.cimi.teams.org.api.TeamArchivedEvent;
import com.cimi.teams.org.api.TeamCreatedEvent;
import com.cimi.teams.org.api.TeamMemberAddedEvent;
import com.cimi.teams.org.api.TeamMemberDto;
import com.cimi.teams.org.api.TeamMemberPausedEvent;
import com.cimi.teams.org.api.TeamMemberRemovedEvent;
import com.cimi.teams.org.api.TeamSummaryDto;
import com.cimi.teams.org.api.TeamValidationIssueDto;
import com.cimi.teams.org.api.TeamValidationResponseDto;
import com.cimi.teams.org.api.TeamVersionDto;
import com.cimi.teams.org.domain.MemberSnapshot;
import com.cimi.teams.org.domain.TeamDomainRules;
import com.cimi.teams.org.domain.TeamMemberRole;
import com.cimi.teams.org.domain.TeamMemberStatus;
import com.cimi.teams.org.domain.TeamMemberType;
import com.cimi.teams.org.domain.TeamStatus;
import com.cimi.teams.org.domain.TeamValidationResult;
import com.cimi.teams.org.infrastructure.TeamEntity;
import com.cimi.teams.org.infrastructure.TeamMapper;
import com.cimi.teams.org.infrastructure.TeamMemberEntity;
import com.cimi.teams.org.infrastructure.TeamMemberMapper;
import com.cimi.teams.org.infrastructure.TeamVersionEntity;
import com.cimi.teams.org.infrastructure.TeamVersionMapper;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.project.api.ProjectFacade;
import com.cimi.teams.project.api.ProjectMemberRemovedEvent;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * 组织与团队管理应用服务（TM-001、002、005~009、011、020~025、027、030、031）。
 *
 * <p>同时实现跨模块门面 {@link OrgFacade}，负责事务边界、权限校验、领域规则执行、版本快照持久化与领域事件发布。
 */
@Service
public class OrgApplicationService implements OrgFacade {

  /** 一期内置默认协作定义 ID。 */
  public static final String DEFAULT_COLLAB_DEFINITION_ID = "builtin-default-collab-v1";

  private static final ZoneId BEIJING_ZONE = ZoneId.of("Asia/Shanghai");
  private static final List<String> PRESENT_STATUSES =
      List.of(TeamMemberStatus.ACTIVE.name(), TeamMemberStatus.PAUSED.name());
  private static final String INITIAL_VERSION_REMARK = "初始版本";
  private static final String SCOPE_MINE = "MINE";
  private static final String SCOPE_MANAGED = "MANAGED";
  private static final String SCOPE_PROJECT = "PROJECT";
  private static final String REMOVE_REASON_MANUAL = "MANUAL_REMOVE";
  private static final String REMOVE_REASON_PROJECT_MEMBER_REMOVED = "PROJECT_MEMBER_REMOVED";

  private static final String COL_ID = "id";
  private static final String COL_VERSION = "version";
  private static final String COL_NAME = "name";
  private static final String COL_DESCRIPTION = "description";
  private static final String COL_ICON = "icon";
  private static final String COL_STATUS = "status";
  private static final String COL_ARCHIVED_AT = "archived_at";
  private static final String COL_CURRENT_VERSION_ID = "current_version_id";
  private static final String COL_DISPLAY_NAME = "display_name";
  private static final String COL_TEAM_ROLE = "team_role";
  private static final String COL_RESPONSIBILITY = "responsibility";
  private static final String COL_IS_LEADER = "is_leader";
  private static final String COL_REMOVED_AT = "removed_at";

  private final TeamMapper teamMapper;
  private final TeamMemberMapper memberMapper;
  private final TeamVersionMapper versionMapper;
  private final ProjectFacade projectFacade;
  private final IamFacade iamFacade;
  private final ApplicationEventPublisher eventPublisher;
  private final ObjectMapper objectMapper;

  /**
   * Spring 容器自动装配构造方法。
   *
   * @param teamMapper 团队 Mapper
   * @param memberMapper 团队成员 Mapper
   * @param versionMapper 团队版本 Mapper
   * @param projectFacade 项目模块门面
   * @param iamFacade IAM 模块门面
   * @param eventPublisher Spring 事件发布器
   * @param objectMapperProvider 可选 Jackson ObjectMapper
   */
  @Autowired
  public OrgApplicationService(
      TeamMapper teamMapper,
      TeamMemberMapper memberMapper,
      TeamVersionMapper versionMapper,
      ProjectFacade projectFacade,
      IamFacade iamFacade,
      ApplicationEventPublisher eventPublisher,
      ObjectProvider<ObjectMapper> objectMapperProvider) {
    this(
        teamMapper,
        memberMapper,
        versionMapper,
        projectFacade,
        iamFacade,
        eventPublisher,
        objectMapperProvider.getIfAvailable(() -> JsonMapper.builder().build()));
  }

  /**
   * 显式依赖构造方法（便于单元测试直接注入替身）。
   *
   * @param teamMapper 团队 Mapper
   * @param memberMapper 团队成员 Mapper
   * @param versionMapper 团队版本 Mapper
   * @param projectFacade 项目模块门面
   * @param iamFacade IAM 模块门面
   * @param eventPublisher 事件发布器
   * @param objectMapper JSON 序列化器
   */
  OrgApplicationService(
      TeamMapper teamMapper,
      TeamMemberMapper memberMapper,
      TeamVersionMapper versionMapper,
      ProjectFacade projectFacade,
      IamFacade iamFacade,
      ApplicationEventPublisher eventPublisher,
      ObjectMapper objectMapper) {
    this.teamMapper = Objects.requireNonNull(teamMapper, "teamMapper must not be null");
    this.memberMapper = Objects.requireNonNull(memberMapper, "memberMapper must not be null");
    this.versionMapper = Objects.requireNonNull(versionMapper, "versionMapper must not be null");
    this.projectFacade = Objects.requireNonNull(projectFacade, "projectFacade must not be null");
    this.iamFacade = Objects.requireNonNull(iamFacade, "iamFacade must not be null");
    this.eventPublisher = Objects.requireNonNull(eventPublisher, "eventPublisher must not be null");
    this.objectMapper = objectMapper == null ? JsonMapper.builder().build() : objectMapper;
  }

  // ==================== 团队生命周期用例 ====================

  /**
   * TM-001：创建团队，校验项目活跃与权限，自动添加创建人为 {@code OWNER} 成员、生成 v1 不可变配置版本并发布 {@link TeamCreatedEvent}。
   *
   * @param operatorUserId 创建人用户 ID
   * @param superAdmin 是否平台超级管理员
   * @param command 创建团队命令
   * @return 创建后的团队摘要
   */
  @Transactional(rollbackFor = Exception.class)
  public TeamSummaryDto createTeam(
      String operatorUserId, boolean superAdmin, CreateTeamCommand command) {
    return createTeam(operatorUserId, superAdmin, command, null);
  }

  @Transactional(rollbackFor = Exception.class)
  public TeamSummaryDto personalTeam(
      String user, String project, String agent, String displayName) {
    requireOperator(user);
    projectFacade.requireActiveProject(project);
    if (!projectFacade.isContributor(project, user))
      throw new BizException(CommonErrorCode.COMMON_4030);
    teamMapper.lockPersonalTeam("DIRECT:" + project + ":" + user + ":" + agent);
    TeamEntity existing =
        teamMapper.selectOne(
            new LambdaQueryWrapper<TeamEntity>()
                .eq(TeamEntity::getProjectId, project)
                .eq(TeamEntity::getOwnerUserId, user)
                .eq(TeamEntity::getDirectAgentId, agent));
    if (existing != null) {
      if (!isTeamMember(existing.getId(), user))
        throw new BizException(CommonErrorCode.COMMON_4030);
      // 私聊只有一名固定 Bot。用户重新发起私聊时，恢复已重新启用的 Bot。
      if (TeamStatus.ACTIVE.name().equals(existing.getStatus())) {
        TeamMemberEntity paused =
            memberMapper.selectOne(
                new LambdaQueryWrapper<TeamMemberEntity>()
                    .eq(TeamMemberEntity::getTeamId, existing.getId())
                    .eq(TeamMemberEntity::getAgentDefinitionId, agent)
                    .eq(TeamMemberEntity::getStatus, TeamMemberStatus.PAUSED.name()));
        if (paused != null) resumeMember(existing.getId(), paused.getId(), user, false, "重新发起私聊");
      }
      return toTeamDto(existing, countPresentMembers(existing.getId()));
    }
    var command = new CreateTeamCommand(project, "私聊 " + IdGenerator.nextId(), null, null, null);
    String id = createTeam(user, false, command, agent).id();
    var bot = new AddTeamMemberItem("AGENT", null, agent, displayName, "MEMBER", null);
    TeamMemberDto member = addMembers(id, user, false, List.of(bot)).get(0);
    setLeader(id, member.id(), user, false);
    return getTeamDetail(id, user, false);
  }

  private TeamSummaryDto createTeam(
      String operatorUserId, boolean superAdmin, CreateTeamCommand command, String directAgentId) {
    requireOperator(operatorUserId);
    if (command == null || command.projectId() == null || command.projectId().isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "所属项目 ID 不能为空");
    }
    String projectId = command.projectId().trim();
    projectFacade.requireActiveProject(projectId);
    if (directAgentId == null
        && !superAdmin
        && !projectFacade.hasProjectAdminRole(projectId, operatorUserId)) {
      throw new BizException(CommonErrorCode.COMMON_4030, "仅项目 OWNER 或 ADMIN 可以创建团队");
    }

    UserSummaryDto creator = iamFacade.requireActiveUser(operatorUserId);
    String validatedName = TeamDomainRules.validateTeamName(command.name());
    TeamDomainRules.validateDescription(command.description());
    TeamDomainRules.validateIcon(command.icon());

    Long duplicateNameCount =
        teamMapper.selectCount(
            new LambdaQueryWrapper<TeamEntity>()
                .eq(TeamEntity::getProjectId, projectId)
                .eq(TeamEntity::getName, validatedName));
    if (duplicateNameCount != null && duplicateNameCount > 0) {
      throw new BizException(CommonErrorCode.COMMON_4091, "项目下已存在同名团队: " + validatedName);
    }

    String collabDefId =
        (command.collabDefinitionId() == null || command.collabDefinitionId().isBlank())
            ? DEFAULT_COLLAB_DEFINITION_ID
            : command.collabDefinitionId().trim();

    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);
    String teamId = IdGenerator.nextId();
    String versionId = IdGenerator.nextId();

    TeamEntity team = new TeamEntity();
    team.setId(teamId);
    team.setProjectId(projectId);
    team.setClientKey(command.clientKey());
    team.setDirectAgentId(directAgentId);
    team.setName(validatedName);
    team.setDescription(command.description());
    team.setIcon(command.icon());
    team.setStatus(TeamStatus.ACTIVE.name());
    team.setOwnerUserId(operatorUserId);
    team.setCurrentVersionId(versionId);
    team.setCollabDefinitionId(collabDefId);
    team.setHasRun(false);
    team.setVersion(0);
    team.setIsDelete(0);
    team.setCreateBy(operatorUserId);
    team.setCreateTime(now);
    team.setUpdateBy(operatorUserId);
    team.setUpdateTime(now);
    teamMapper.insert(team);

    String creatorDisplayName =
        (creator.displayName() != null && !creator.displayName().isBlank())
            ? TeamDomainRules.validateDisplayName(creator.displayName())
            : TeamDomainRules.validateDisplayName(creator.username());

    TeamMemberEntity ownerMember = new TeamMemberEntity();
    ownerMember.setId(IdGenerator.nextId());
    ownerMember.setTeamId(teamId);
    ownerMember.setMemberType(TeamMemberType.HUMAN.name());
    ownerMember.setUserId(operatorUserId);
    ownerMember.setDisplayName(creatorDisplayName);
    ownerMember.setTeamRole(TeamMemberRole.OWNER.name());
    ownerMember.setLeader(false);
    ownerMember.setStatus(TeamMemberStatus.ACTIVE.name());
    ownerMember.setJoinedAt(now);
    ownerMember.setVersion(0);
    ownerMember.setIsDelete(0);
    ownerMember.setCreateBy(operatorUserId);
    ownerMember.setCreateTime(now);
    ownerMember.setUpdateBy(operatorUserId);
    ownerMember.setUpdateTime(now);
    memberMapper.insert(ownerMember);

    TeamVersionEntity initialVersion = new TeamVersionEntity();
    initialVersion.setId(versionId);
    initialVersion.setTeamId(teamId);
    initialVersion.setVersionNo(1);
    initialVersion.setSnapshot(buildSnapshotJson(team, List.of(ownerMember)));
    initialVersion.setRemark(INITIAL_VERSION_REMARK);
    initialVersion.setConfirmedBy(operatorUserId);
    initialVersion.setConfirmedAt(now);
    initialVersion.setIsDelete(0);
    initialVersion.setCreateBy(operatorUserId);
    initialVersion.setCreateTime(now);
    initialVersion.setUpdateBy(operatorUserId);
    initialVersion.setUpdateTime(now);
    versionMapper.insert(initialVersion);

    eventPublisher.publishEvent(
        TeamCreatedEvent.of(
            teamId, projectId, validatedName, operatorUserId, ownerMember.getId(), versionId));

    return toTeamDto(team, 1L);
  }

  /**
   * TM-005：查询团队列表（支持按项目、状态、范围 {@code MINE/MANAGED/PROJECT} 与关键词筛选）。
   *
   * @param operatorUserId 当前用户 ID
   * @param superAdmin 是否平台超级管理员
   * @param query 查询条件
   * @return 符合条件的团队列表
   */
  public List<TeamSummaryDto> listTeams(
      String operatorUserId, boolean superAdmin, TeamListQuery query) {
    requireOperator(operatorUserId);
    String scope =
        (query == null || query.scope() == null || query.scope().isBlank())
            ? SCOPE_MINE
            : query.scope().trim().toUpperCase(Locale.ROOT);
    String projectId =
        (query == null || query.projectId() == null || query.projectId().isBlank())
            ? null
            : query.projectId().trim();
    TeamStatus statusFilter =
        (query == null || query.status() == null || query.status().isBlank())
            ? null
            : TeamStatus.fromCode(query.status());
    String keyword =
        (query == null || query.keyword() == null || query.keyword().isBlank())
            ? null
            : query.keyword().trim().toLowerCase(Locale.ROOT);

    List<TeamEntity> candidates;
    if (SCOPE_PROJECT.equals(scope)) {
      if (projectId == null) {
        throw new BizException(CommonErrorCode.COMMON_4000, "scope=PROJECT 时必须指定 projectId");
      }
      if (!superAdmin && !projectFacade.isProjectMember(projectId, operatorUserId)) {
        throw new BizException(CommonErrorCode.COMMON_4030, "无权查看该项目下的团队列表");
      }
      LambdaQueryWrapper<TeamEntity> wrapper =
          new LambdaQueryWrapper<TeamEntity>()
              .eq(TeamEntity::getProjectId, projectId)
              .isNull(TeamEntity::getDirectAgentId)
              .orderByDesc(TeamEntity::getCreateTime);
      if (statusFilter != null) {
        wrapper.eq(TeamEntity::getStatus, statusFilter.name());
      }
      candidates = teamMapper.selectList(wrapper);
    } else {
      LambdaQueryWrapper<TeamMemberEntity> memberQuery =
          new LambdaQueryWrapper<TeamMemberEntity>()
              .eq(TeamMemberEntity::getMemberType, TeamMemberType.HUMAN.name())
              .eq(TeamMemberEntity::getUserId, operatorUserId)
              .eq(TeamMemberEntity::getStatus, TeamMemberStatus.ACTIVE.name());
      if (SCOPE_MANAGED.equals(scope)) {
        memberQuery.in(
            TeamMemberEntity::getTeamRole,
            List.of(TeamMemberRole.OWNER.name(), TeamMemberRole.ADMIN.name()));
      } else if (!SCOPE_MINE.equals(scope)) {
        throw new BizException(CommonErrorCode.COMMON_4000, "不支持的查询范围 scope: " + scope);
      }
      List<TeamMemberEntity> myMemberships = memberMapper.selectList(memberQuery);
      if (myMemberships == null || myMemberships.isEmpty()) {
        return List.of();
      }
      Set<String> teamIds = new HashSet<>();
      for (TeamMemberEntity m : myMemberships) {
        teamIds.add(m.getTeamId());
      }
      LambdaQueryWrapper<TeamEntity> teamQuery =
          new LambdaQueryWrapper<TeamEntity>()
              .in(TeamEntity::getId, teamIds)
              .orderByDesc(TeamEntity::getCreateTime);
      if (projectId != null) {
        teamQuery.eq(TeamEntity::getProjectId, projectId);
      }
      if (statusFilter != null) {
        teamQuery.eq(TeamEntity::getStatus, statusFilter.name());
      }
      candidates = teamMapper.selectList(teamQuery);
    }

    if (candidates == null || candidates.isEmpty()) {
      return List.of();
    }

    List<TeamSummaryDto> result = new ArrayList<>();
    for (TeamEntity team : candidates) {
      if (keyword != null && !matchesKeyword(team, keyword)) {
        continue;
      }
      result.add(toTeamDto(team, countPresentMembers(team.getId())));
    }
    return result;
  }

  /**
   * TM-006：查询团队详情。
   *
   * @param teamId 团队 ID
   * @param operatorUserId 当前用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 团队详情
   */
  public TeamSummaryDto getTeamDetail(String teamId, String operatorUserId, boolean superAdmin) {
    requireOperator(operatorUserId);
    TeamEntity team = requireTeamEntity(teamId);
    requireReadAccess(team, operatorUserId, superAdmin);
    return toTeamDto(team, countPresentMembers(teamId));
  }

  /**
   * TM-002：修改团队基本信息（名称、描述、图标，支持乐观锁校验）。
   *
   * @param teamId 团队 ID
   * @param operatorUserId 操作人用户 ID
   * @param superAdmin 是否平台超级管理员
   * @param command 更新命令
   * @return 更新后的团队摘要
   */
  @Transactional(rollbackFor = Exception.class)
  public TeamSummaryDto updateTeam(
      String teamId, String operatorUserId, boolean superAdmin, UpdateTeamCommand command) {
    requireOperator(operatorUserId);
    if (command == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "更新团队参数不能为空");
    }
    TeamEntity team = requireTeamEntity(teamId);
    requireTeamManagePermission(teamId, operatorUserId, superAdmin);
    TeamDomainRules.assertNotArchived(TeamStatus.fromCode(team.getStatus()));
    TeamDomainRules.assertVersionMatches(command.expectedVersion(), team.getVersion());

    String newName =
        command.name() != null ? TeamDomainRules.validateTeamName(command.name()) : team.getName();
    String newDescription =
        command.description() != null ? command.description() : team.getDescription();
    String newIcon = command.icon() != null ? command.icon() : team.getIcon();
    TeamDomainRules.validateDescription(newDescription);
    TeamDomainRules.validateIcon(newIcon);

    if (!Objects.equals(newName, team.getName())) {
      Long duplicateCount =
          teamMapper.selectCount(
              new LambdaQueryWrapper<TeamEntity>()
                  .eq(TeamEntity::getProjectId, team.getProjectId())
                  .eq(TeamEntity::getName, newName)
                  .ne(TeamEntity::getId, teamId));
      if (duplicateCount != null && duplicateCount > 0) {
        throw new BizException(CommonErrorCode.COMMON_4091, "项目下已存在同名团队: " + newName);
      }
    }

    int currentVersion = team.getVersion() == null ? 0 : team.getVersion();
    int nextVersion = currentVersion + 1;
    int updated =
        teamMapper.update(
            null,
            new UpdateWrapper<TeamEntity>()
                .eq(COL_ID, teamId)
                .eq(COL_VERSION, currentVersion)
                .set(COL_NAME, newName)
                .set(COL_DESCRIPTION, newDescription)
                .set(COL_ICON, newIcon)
                .set(COL_VERSION, nextVersion));
    if (updated == 0) {
      throw new BizException(
          CommonErrorCode.COMMON_4090,
          "团队已被其他操作修改，请刷新后重试",
          Map.of("currentVersion", currentVersion));
    }

    team.setName(newName);
    team.setDescription(newDescription);
    team.setIcon(newIcon);
    team.setVersion(nextVersion);
    return toTeamDto(team, countPresentMembers(teamId));
  }

  /**
   * TM-007：停用团队（停止接收新委托，已有任务继续）。
   *
   * @param teamId 团队 ID
   * @param operatorUserId 操作人用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 停用后的团队摘要
   */
  @Transactional(rollbackFor = Exception.class)
  public TeamSummaryDto disableTeam(String teamId, String operatorUserId, boolean superAdmin) {
    requireOperator(operatorUserId);
    TeamEntity team = requireTeamEntity(teamId);
    requireTeamManagePermission(teamId, operatorUserId, superAdmin);
    TeamDomainRules.assertCanDisable(TeamStatus.fromCode(team.getStatus()));

    int currentVersion = team.getVersion() == null ? 0 : team.getVersion();
    int nextVersion = currentVersion + 1;
    int updated =
        teamMapper.update(
            null,
            new UpdateWrapper<TeamEntity>()
                .eq(COL_ID, teamId)
                .eq(COL_VERSION, currentVersion)
                .set(COL_STATUS, TeamStatus.DISABLED.name())
                .set(COL_VERSION, nextVersion));
    if (updated == 0) {
      throw new BizException(CommonErrorCode.COMMON_4090, "团队状态已被其他操作修改，请刷新后重试");
    }

    team.setStatus(TeamStatus.DISABLED.name());
    team.setVersion(nextVersion);
    return toTeamDto(team, countPresentMembers(teamId));
  }

  /**
   * TM-008：重新启用已停用团队。
   *
   * @param teamId 团队 ID
   * @param operatorUserId 操作人用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 启用后的团队摘要
   */
  @Transactional(rollbackFor = Exception.class)
  public TeamSummaryDto enableTeam(String teamId, String operatorUserId, boolean superAdmin) {
    requireOperator(operatorUserId);
    TeamEntity team = requireTeamEntity(teamId);
    requireTeamManagePermission(teamId, operatorUserId, superAdmin);
    TeamDomainRules.assertCanEnable(TeamStatus.fromCode(team.getStatus()));

    int currentVersion = team.getVersion() == null ? 0 : team.getVersion();
    int nextVersion = currentVersion + 1;
    int updated =
        teamMapper.update(
            null,
            new UpdateWrapper<TeamEntity>()
                .eq(COL_ID, teamId)
                .eq(COL_VERSION, currentVersion)
                .set(COL_STATUS, TeamStatus.ACTIVE.name())
                .set(COL_VERSION, nextVersion));
    if (updated == 0) {
      throw new BizException(CommonErrorCode.COMMON_4090, "团队状态已被其他操作修改，请刷新后重试");
    }

    team.setStatus(TeamStatus.ACTIVE.name());
    team.setVersion(nextVersion);
    return toTeamDto(team, countPresentMembers(teamId));
  }

  /**
   * TM-009：归档团队（仅团队 OWNER 或平台 SUPER_ADMIN，归档后发布 {@link TeamArchivedEvent}）。
   *
   * @param teamId 团队 ID
   * @param operatorUserId 操作人用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 归档后的团队摘要
   */
  @Transactional(rollbackFor = Exception.class)
  public TeamSummaryDto archiveTeam(String teamId, String operatorUserId, boolean superAdmin) {
    requireOperator(operatorUserId);
    TeamEntity team = requireTeamEntity(teamId);
    requireTeamOwnerPermission(teamId, operatorUserId, superAdmin);
    TeamDomainRules.assertCanArchive(TeamStatus.fromCode(team.getStatus()), false);

    LocalDateTime archivedAt = LocalDateTime.now(BEIJING_ZONE);
    int currentVersion = team.getVersion() == null ? 0 : team.getVersion();
    int nextVersion = currentVersion + 1;
    int updated =
        teamMapper.update(
            null,
            new UpdateWrapper<TeamEntity>()
                .eq(COL_ID, teamId)
                .eq(COL_VERSION, currentVersion)
                .set("status_before_archive", team.getStatus())
                .set(COL_STATUS, TeamStatus.ARCHIVED.name())
                .set(COL_ARCHIVED_AT, archivedAt)
                .set(COL_VERSION, nextVersion));
    if (updated == 0) {
      throw new BizException(CommonErrorCode.COMMON_4090, "团队状态已被其他操作修改，请刷新后重试");
    }

    team.setStatus(TeamStatus.ARCHIVED.name());
    team.setArchivedAt(archivedAt);
    team.setVersion(nextVersion);
    eventPublisher.publishEvent(TeamArchivedEvent.of(teamId, team.getProjectId(), operatorUserId));
    return toTeamDto(team, countPresentMembers(teamId));
  }

  /**
   * TM-011：删除从未运行过任务的团队（仅团队 OWNER 或平台 SUPER_ADMIN）。
   *
   * @param teamId 团队 ID
   * @param operatorUserId 操作人用户 ID
   * @param superAdmin 是否平台超级管理员
   */
  @Transactional(rollbackFor = Exception.class)
  public void deleteTeam(String teamId, String operatorUserId, boolean superAdmin) {
    requireOperator(operatorUserId);
    TeamEntity team = requireTeamEntity(teamId);
    requireTeamOwnerPermission(teamId, operatorUserId, superAdmin);
    TeamDomainRules.assertCanDelete(
        TeamStatus.fromCode(team.getStatus()), Boolean.TRUE.equals(team.getHasRun()));
    teamMapper.deleteById(teamId);
  }

  // ==================== 成员与 Leader 管理用例 ====================

  /**
   * TM-027：查询团队成员列表（支持按成员类型与状态筛选）。
   *
   * @param teamId 团队 ID
   * @param operatorUserId 当前用户 ID
   * @param superAdmin 是否平台超级管理员
   * @param typeFilter 成员类型筛选（可选）
   * @param statusFilter 成员状态筛选（可选，缺省仅返回在团队中的成员）
   * @return 成员列表
   */
  public List<TeamMemberDto> listMembers(
      String teamId,
      String operatorUserId,
      boolean superAdmin,
      String typeFilter,
      String statusFilter) {
    requireOperator(operatorUserId);
    TeamEntity team = requireTeamEntity(teamId);
    requireReadAccess(team, operatorUserId, superAdmin);

    LambdaQueryWrapper<TeamMemberEntity> wrapper =
        new LambdaQueryWrapper<TeamMemberEntity>()
            .eq(TeamMemberEntity::getTeamId, teamId)
            .orderByAsc(TeamMemberEntity::getJoinedAt);
    if (typeFilter != null && !typeFilter.isBlank()) {
      wrapper.eq(TeamMemberEntity::getMemberType, TeamMemberType.fromCode(typeFilter).name());
    }
    if (statusFilter != null && !statusFilter.isBlank()) {
      wrapper.eq(TeamMemberEntity::getStatus, TeamMemberStatus.fromCode(statusFilter).name());
    } else {
      wrapper.in(TeamMemberEntity::getStatus, PRESENT_STATUSES);
    }

    List<TeamMemberEntity> entities = memberMapper.selectList(wrapper);
    if (entities == null || entities.isEmpty()) {
      return List.of();
    }
    return entities.stream().map(this::toMemberDto).toList();
  }

  /**
   * TM-027：查询团队成员详情。
   *
   * @param teamId 团队 ID
   * @param memberId 成员 ID
   * @param operatorUserId 当前用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 成员详情
   */
  public TeamMemberDto getMemberDetail(
      String teamId, String memberId, String operatorUserId, boolean superAdmin) {
    requireOperator(operatorUserId);
    TeamEntity team = requireTeamEntity(teamId);
    requireReadAccess(team, operatorUserId, superAdmin);
    return toMemberDto(requireMemberEntity(teamId, memberId));
  }

  /**
   * TM-020 / TM-021：批量添加团队成员（真人或 Agent）并逐条发布 {@link TeamMemberAddedEvent}。
   *
   * @param teamId 团队 ID
   * @param operatorUserId 操作人用户 ID
   * @param superAdmin 是否平台超级管理员
   * @param items 待添加成员列表
   * @return 新增成功的成员列表
   */
  @Transactional(rollbackFor = Exception.class)
  public List<TeamMemberDto> addMembers(
      String teamId, String operatorUserId, boolean superAdmin, List<AddTeamMemberItem> items) {
    requireOperator(operatorUserId);
    if (items == null || items.isEmpty()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "待添加成员列表不能为空");
    }
    TeamEntity team = requireTeamEntity(teamId);
    TeamMemberEntity operatorMember =
        requireTeamManagePermission(teamId, operatorUserId, superAdmin);
    TeamDomainRules.assertNotArchived(TeamStatus.fromCode(team.getStatus()));

    List<TeamMemberEntity> existingPresent = listPresentMemberEntities(teamId);
    if (team.getDirectAgentId() != null
        && (!team.getOwnerUserId().equals(operatorUserId)
            || existingPresent.size() != 1
            || items.size() != 1
            || !"AGENT".equals(items.get(0).type())
            || !team.getDirectAgentId().equals(items.get(0).agentDefinitionId()))) {
      throw new BizException(CommonErrorCode.COMMON_4030, "私聊不能添加其他成员");
    }
    Set<String> existingHumanUserIds = new HashSet<>();
    Set<String> existingDisplayNames = new HashSet<>();
    for (TeamMemberEntity m : existingPresent) {
      if (TeamMemberType.HUMAN.name().equals(m.getMemberType()) && m.getUserId() != null) {
        existingHumanUserIds.add(m.getUserId());
      }
      if (m.getDisplayName() != null) {
        existingDisplayNames.add(m.getDisplayName());
      }
    }

    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);
    List<TeamMemberDto> created = new ArrayList<>();
    for (AddTeamMemberItem item : items) {
      if (item == null) {
        throw new BizException(CommonErrorCode.COMMON_4000, "成员项不能为空");
      }
      TeamMemberType memberType = TeamMemberType.fromCode(item.type());
      TeamMemberRole role = TeamDomainRules.resolveMemberRole(memberType, item.teamRole());
      if (role == TeamMemberRole.OWNER
          && !superAdmin
          && (operatorMember == null
              || !TeamMemberRole.OWNER.name().equals(operatorMember.getTeamRole()))) {
        throw new BizException(CommonErrorCode.COMMON_4030, "仅团队 OWNER 可以添加 OWNER 成员");
      }
      TeamDomainRules.validateResponsibility(item.responsibility());

      String userId = null;
      String agentDefId = null;
      String displayName;
      if (memberType == TeamMemberType.HUMAN) {
        if (item.userId() == null || item.userId().isBlank()) {
          throw new BizException(CommonErrorCode.COMMON_4000, "真人成员必须指定 userId");
        }
        userId = item.userId().trim();
        UserSummaryDto user = iamFacade.requireActiveUser(userId);
        if (!projectFacade.isProjectMember(team.getProjectId(), userId)) {
          throw new BizException(TeamsErrorCode.PRJ_4222, "用户不是所属项目成员，不能加入团队: " + userId);
        }
        if (existingHumanUserIds.contains(userId)) {
          throw new BizException(TeamsErrorCode.TEAM_4091, "用户已在团队中: " + userId);
        }
        String rawName =
            (item.displayName() != null && !item.displayName().isBlank())
                ? item.displayName()
                : (user.displayName() != null && !user.displayName().isBlank()
                    ? user.displayName()
                    : user.username());
        displayName = TeamDomainRules.validateDisplayName(rawName);
      } else {
        if (item.agentDefinitionId() == null || item.agentDefinitionId().isBlank()) {
          throw new BizException(CommonErrorCode.COMMON_4000, "Agent 成员必须指定 agentDefinitionId");
        }
        agentDefId = item.agentDefinitionId().trim();
        displayName = TeamDomainRules.validateDisplayName(item.displayName());
      }

      if (existingDisplayNames.contains(displayName)) {
        throw new BizException(TeamsErrorCode.TEAM_4091, "团队内成员显示名重复: " + displayName);
      }

      TeamMemberEntity entity = new TeamMemberEntity();
      entity.setId(IdGenerator.nextId());
      entity.setTeamId(teamId);
      entity.setMemberType(memberType.name());
      entity.setUserId(userId);
      entity.setAgentDefinitionId(agentDefId);
      entity.setDisplayName(displayName);
      entity.setTeamRole(role.name());
      entity.setLeader(false);
      entity.setResponsibility(item.responsibility());
      entity.setStatus(TeamMemberStatus.ACTIVE.name());
      entity.setJoinedAt(now);
      entity.setVersion(0);
      entity.setIsDelete(0);
      entity.setCreateBy(operatorUserId);
      entity.setCreateTime(now);
      entity.setUpdateBy(operatorUserId);
      entity.setUpdateTime(now);
      memberMapper.insert(entity);

      if (userId != null) {
        existingHumanUserIds.add(userId);
      }
      existingDisplayNames.add(displayName);

      eventPublisher.publishEvent(
          TeamMemberAddedEvent.of(
              teamId,
              team.getProjectId(),
              entity.getId(),
              memberType.name(),
              userId,
              agentDefId,
              displayName,
              role.name(),
              operatorUserId));
      created.add(toMemberDto(entity));
    }
    return created;
  }

  /**
   * TM-023 / TM-024：修改团队成员显示名、角色与职责说明。
   *
   * @param teamId 团队 ID
   * @param memberId 成员 ID
   * @param operatorUserId 操作人用户 ID
   * @param superAdmin 是否平台超级管理员
   * @param command 更新命令
   * @return 更新后的成员信息
   */
  @Transactional(rollbackFor = Exception.class)
  public TeamMemberDto updateMember(
      String teamId,
      String memberId,
      String operatorUserId,
      boolean superAdmin,
      UpdateTeamMemberCommand command) {
    requireOperator(operatorUserId);
    if (command == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "更新成员参数不能为空");
    }
    TeamEntity team = requireTeamEntity(teamId);
    TeamMemberEntity operatorMember =
        requireTeamManagePermission(teamId, operatorUserId, superAdmin);
    TeamDomainRules.assertNotArchived(TeamStatus.fromCode(team.getStatus()));

    TeamMemberEntity target = requirePresentMemberEntity(teamId, memberId);
    TeamDomainRules.assertVersionMatches(command.expectedVersion(), target.getVersion());

    String newDisplayName =
        command.displayName() != null
            ? TeamDomainRules.validateDisplayName(command.displayName())
            : target.getDisplayName();
    if (!Objects.equals(newDisplayName, target.getDisplayName())) {
      Long duplicateName =
          memberMapper.selectCount(
              new LambdaQueryWrapper<TeamMemberEntity>()
                  .eq(TeamMemberEntity::getTeamId, teamId)
                  .eq(TeamMemberEntity::getDisplayName, newDisplayName)
                  .in(TeamMemberEntity::getStatus, PRESENT_STATUSES)
                  .ne(TeamMemberEntity::getId, memberId));
      if (duplicateName != null && duplicateName > 0) {
        throw new BizException(TeamsErrorCode.TEAM_4091, "团队内成员显示名重复: " + newDisplayName);
      }
    }

    TeamMemberType memberType = TeamMemberType.fromCode(target.getMemberType());
    TeamMemberRole currentRole = TeamMemberRole.fromCode(target.getTeamRole());
    TeamMemberRole newRole =
        command.teamRole() != null ? TeamMemberRole.fromCode(command.teamRole()) : currentRole;
    if (newRole != currentRole) {
      boolean involvesOwner =
          currentRole == TeamMemberRole.OWNER || newRole == TeamMemberRole.OWNER;
      if (involvesOwner
          && !superAdmin
          && (operatorMember == null
              || !TeamMemberRole.OWNER.name().equals(operatorMember.getTeamRole()))) {
        throw new BizException(CommonErrorCode.COMMON_4030, "仅团队 OWNER 可以授予或撤销 OWNER 角色");
      }
      long ownerCount = countActiveOwners(teamId);
      TeamDomainRules.assertCanChangeMemberRole(memberType, currentRole, newRole, ownerCount);
    }

    String newResponsibility =
        command.responsibility() != null ? command.responsibility() : target.getResponsibility();
    TeamDomainRules.validateResponsibility(newResponsibility);

    int currentVersion = target.getVersion() == null ? 0 : target.getVersion();
    int nextVersion = currentVersion + 1;
    int updated =
        memberMapper.update(
            null,
            new UpdateWrapper<TeamMemberEntity>()
                .eq(COL_ID, memberId)
                .eq(COL_VERSION, currentVersion)
                .set(COL_DISPLAY_NAME, newDisplayName)
                .set(COL_TEAM_ROLE, newRole.name())
                .set(COL_RESPONSIBILITY, newResponsibility)
                .set(COL_VERSION, nextVersion));
    if (updated == 0) {
      throw new BizException(CommonErrorCode.COMMON_4090, "成员信息已被其他操作修改，请刷新后重试");
    }

    target.setDisplayName(newDisplayName);
    target.setTeamRole(newRole.name());
    target.setResponsibility(newResponsibility);
    target.setVersion(nextVersion);
    return toMemberDto(target);
  }

  /**
   * TM-025：设置团队 Leader（原 Leader 自动取消，保证唯一性）。
   *
   * @param teamId 团队 ID
   * @param memberId 新 Leader 成员 ID
   * @param operatorUserId 操作人用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 设为 Leader 后的成员信息
   */
  @Transactional(rollbackFor = Exception.class)
  public TeamMemberDto setLeader(
      String teamId, String memberId, String operatorUserId, boolean superAdmin) {
    requireOperator(operatorUserId);
    TeamEntity team = requireTeamEntity(teamId);
    requireTeamManagePermission(teamId, operatorUserId, superAdmin);
    TeamDomainRules.assertNotArchived(TeamStatus.fromCode(team.getStatus()));

    TeamMemberEntity target = requirePresentMemberEntity(teamId, memberId);
    TeamDomainRules.assertCanSetLeader(TeamMemberStatus.fromCode(target.getStatus()));

    List<TeamMemberEntity> currentLeaders =
        memberMapper.selectList(
            new LambdaQueryWrapper<TeamMemberEntity>()
                .eq(TeamMemberEntity::getTeamId, teamId)
                .eq(TeamMemberEntity::getLeader, true)
                .in(TeamMemberEntity::getStatus, PRESENT_STATUSES));
    if (currentLeaders != null) {
      for (TeamMemberEntity oldLeader : currentLeaders) {
        if (!memberId.equals(oldLeader.getId())) {
          memberMapper.update(
              null,
              new UpdateWrapper<TeamMemberEntity>()
                  .eq(COL_ID, oldLeader.getId())
                  .set(COL_IS_LEADER, false));
        }
      }
    }

    if (!Boolean.TRUE.equals(target.getLeader())) {
      int currentVersion = target.getVersion() == null ? 0 : target.getVersion();
      int nextVersion = currentVersion + 1;
      memberMapper.update(
          null,
          new UpdateWrapper<TeamMemberEntity>()
              .eq(COL_ID, memberId)
              .set(COL_IS_LEADER, true)
              .set(COL_VERSION, nextVersion));
      target.setLeader(true);
      target.setVersion(nextVersion);
    }
    return toMemberDto(target);
  }

  /**
   * TM-025：取消团队当前 Leader。
   *
   * @param teamId 团队 ID
   * @param operatorUserId 操作人用户 ID
   * @param superAdmin 是否平台超级管理员
   */
  @Transactional(rollbackFor = Exception.class)
  public void clearLeader(String teamId, String operatorUserId, boolean superAdmin) {
    requireOperator(operatorUserId);
    TeamEntity team = requireTeamEntity(teamId);
    requireTeamManagePermission(teamId, operatorUserId, superAdmin);
    TeamDomainRules.assertNotArchived(TeamStatus.fromCode(team.getStatus()));

    memberMapper.update(
        null,
        new UpdateWrapper<TeamMemberEntity>()
            .eq("team_id", teamId)
            .eq(COL_IS_LEADER, true)
            .set(COL_IS_LEADER, false));
  }

  /**
   * 暂停 Agent 成员并发布 {@link TeamMemberPausedEvent}（{@code paused = true}）。
   *
   * @param teamId 团队 ID
   * @param memberId 成员 ID
   * @param operatorUserId 操作人用户 ID
   * @param superAdmin 是否平台超级管理员
   * @param reason 暂停原因（可选）
   * @return 暂停后的成员信息
   */
  @Transactional(rollbackFor = Exception.class)
  public TeamMemberDto pauseMember(
      String teamId, String memberId, String operatorUserId, boolean superAdmin, String reason) {
    requireOperator(operatorUserId);
    TeamEntity team = requireTeamEntity(teamId);
    requireTeamManagePermission(teamId, operatorUserId, superAdmin);
    TeamDomainRules.assertNotArchived(TeamStatus.fromCode(team.getStatus()));

    TeamMemberEntity target = requirePresentMemberEntity(teamId, memberId);
    TeamDomainRules.assertCanPauseMember(
        TeamMemberType.fromCode(target.getMemberType()),
        TeamMemberStatus.fromCode(target.getStatus()));

    int currentVersion = target.getVersion() == null ? 0 : target.getVersion();
    int nextVersion = currentVersion + 1;
    int updated =
        memberMapper.update(
            null,
            new UpdateWrapper<TeamMemberEntity>()
                .eq(COL_ID, memberId)
                .eq(COL_VERSION, currentVersion)
                .set(COL_STATUS, TeamMemberStatus.PAUSED.name())
                .set(COL_VERSION, nextVersion));
    if (updated == 0) {
      throw new BizException(CommonErrorCode.COMMON_4090, "成员状态已被其他操作修改，请刷新后重试");
    }

    target.setStatus(TeamMemberStatus.PAUSED.name());
    target.setVersion(nextVersion);
    eventPublisher.publishEvent(
        TeamMemberPausedEvent.of(
            teamId,
            team.getProjectId(),
            memberId,
            target.getAgentDefinitionId(),
            true,
            operatorUserId,
            reason));
    return toMemberDto(target);
  }

  /**
   * 恢复已暂停的 Agent 成员并发布 {@link TeamMemberPausedEvent}（{@code paused = false}）。
   *
   * @param teamId 团队 ID
   * @param memberId 成员 ID
   * @param operatorUserId 操作人用户 ID
   * @param superAdmin 是否平台超级管理员
   * @param reason 恢复原因（可选）
   * @return 恢复后的成员信息
   */
  @Transactional(rollbackFor = Exception.class)
  public TeamMemberDto resumeMember(
      String teamId, String memberId, String operatorUserId, boolean superAdmin, String reason) {
    requireOperator(operatorUserId);
    TeamEntity team = requireTeamEntity(teamId);
    requireTeamManagePermission(teamId, operatorUserId, superAdmin);
    TeamDomainRules.assertNotArchived(TeamStatus.fromCode(team.getStatus()));

    TeamMemberEntity target = requirePresentMemberEntity(teamId, memberId);
    TeamDomainRules.assertCanResumeMember(
        TeamMemberType.fromCode(target.getMemberType()),
        TeamMemberStatus.fromCode(target.getStatus()));

    int currentVersion = target.getVersion() == null ? 0 : target.getVersion();
    int nextVersion = currentVersion + 1;
    int updated =
        memberMapper.update(
            null,
            new UpdateWrapper<TeamMemberEntity>()
                .eq(COL_ID, memberId)
                .eq(COL_VERSION, currentVersion)
                .set(COL_STATUS, TeamMemberStatus.ACTIVE.name())
                .set(COL_VERSION, nextVersion));
    if (updated == 0) {
      throw new BizException(CommonErrorCode.COMMON_4090, "成员状态已被其他操作修改，请刷新后重试");
    }

    target.setStatus(TeamMemberStatus.ACTIVE.name());
    target.setVersion(nextVersion);
    eventPublisher.publishEvent(
        TeamMemberPausedEvent.of(
            teamId,
            team.getProjectId(),
            memberId,
            target.getAgentDefinitionId(),
            false,
            operatorUserId,
            reason));
    return toMemberDto(target);
  }

  /**
   * TM-022：移除团队成员并发布 {@link TeamMemberRemovedEvent}（供 IM 同步 KICK 与 Session 撤销 MCP 凭证）。
   *
   * @param teamId 团队 ID
   * @param memberId 被移除成员 ID
   * @param operatorUserId 操作人用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 移除结果（含待转交任务/待办提示）
   */
  @Transactional(rollbackFor = Exception.class)
  public RemoveTeamMemberResultDto removeMember(
      String teamId, String memberId, String operatorUserId, boolean superAdmin) {
    requireOperator(operatorUserId);
    TeamEntity team = requireTeamEntity(teamId);
    if (team.getDirectAgentId() != null)
      throw new BizException(CommonErrorCode.COMMON_4030, "不能移除私聊成员");
    TeamMemberEntity operatorMember =
        requireTeamManagePermission(teamId, operatorUserId, superAdmin);
    TeamDomainRules.assertNotArchived(TeamStatus.fromCode(team.getStatus()));

    TeamMemberEntity target = requirePresentMemberEntity(teamId, memberId);
    TeamMemberRole targetRole = TeamMemberRole.fromCode(target.getTeamRole());
    if (targetRole == TeamMemberRole.OWNER) {
      if (!superAdmin
          && (operatorMember == null
              || !TeamMemberRole.OWNER.name().equals(operatorMember.getTeamRole()))) {
        throw new BizException(CommonErrorCode.COMMON_4030, "仅团队 OWNER 可以移除其他 OWNER");
      }
      TeamDomainRules.assertCanRemoveMember(targetRole, countActiveOwners(teamId));
    }

    LocalDateTime removedAt = LocalDateTime.now(BEIJING_ZONE);
    int currentVersion = target.getVersion() == null ? 0 : target.getVersion();
    int nextVersion = currentVersion + 1;
    memberMapper.update(
        null,
        new UpdateWrapper<TeamMemberEntity>()
            .eq(COL_ID, memberId)
            .set(COL_STATUS, TeamMemberStatus.REMOVED.name())
            .set(COL_IS_LEADER, false)
            .set(COL_REMOVED_AT, removedAt)
            .set(COL_VERSION, nextVersion));

    eventPublisher.publishEvent(
        TeamMemberRemovedEvent.of(
            teamId,
            team.getProjectId(),
            memberId,
            target.getMemberType(),
            target.getUserId(),
            target.getAgentDefinitionId(),
            operatorUserId,
            REMOVE_REASON_MANUAL));

    return new RemoveTeamMemberResultDto(true, memberId, List.of(), List.of());
  }

  // ==================== 配置校验与版本管理用例 ====================

  /**
   * TM-030：团队配置完整性校验。
   *
   * @param teamId 团队 ID
   * @param operatorUserId 操作人用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 校验结果与问题列表
   */
  public TeamValidationResponseDto validateTeam(
      String teamId, String operatorUserId, boolean superAdmin) {
    requireOperator(operatorUserId);
    TeamEntity team = requireTeamEntity(teamId);
    requireTeamManagePermission(teamId, operatorUserId, superAdmin);

    List<TeamMemberEntity> present = listPresentMemberEntities(teamId);
    TeamValidationResult result =
        TeamDomainRules.validateTeamConfiguration(
            team.getCollabDefinitionId(), toMemberSnapshots(present));
    List<TeamValidationIssueDto> issues =
        result.issues().stream()
            .map(i -> new TeamValidationIssueDto(i.level(), i.code(), i.memberId(), i.message()))
            .toList();
    return new TeamValidationResponseDto(result.valid(), issues);
  }

  /**
   * TM-031：确认并发布新的不可变团队配置版本快照。
   *
   * @param teamId 团队 ID
   * @param operatorUserId 操作人用户 ID
   * @param superAdmin 是否平台超级管理员
   * @param command 发布版本命令
   * @return 新建版本 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public TeamVersionDto createVersion(
      String teamId, String operatorUserId, boolean superAdmin, CreateTeamVersionCommand command) {
    requireOperator(operatorUserId);
    TeamEntity team = requireTeamEntity(teamId);
    requireTeamManagePermission(teamId, operatorUserId, superAdmin);
    TeamDomainRules.assertNotArchived(TeamStatus.fromCode(team.getStatus()));
    Integer expectedVersion = command == null ? null : command.expectedVersion();
    String remark = command == null ? null : command.remark();
    TeamDomainRules.assertVersionMatches(expectedVersion, team.getVersion());
    TeamDomainRules.validateRemark(remark);

    List<TeamMemberEntity> present = listPresentMemberEntities(teamId);
    TeamValidationResult validation =
        TeamDomainRules.validateTeamConfiguration(
            team.getCollabDefinitionId(), toMemberSnapshots(present));
    if (!validation.valid()) {
      throw new BizException(
          TeamsErrorCode.TEAM_4221, "团队配置校验未通过", Map.of("issues", validation.issues()));
    }

    TeamVersionEntity latest =
        versionMapper.selectOne(
            new LambdaQueryWrapper<TeamVersionEntity>()
                .eq(TeamVersionEntity::getTeamId, teamId)
                .orderByDesc(TeamVersionEntity::getVersionNo)
                .last("limit 1"));
    int nextVersionNo =
        (latest == null || latest.getVersionNo() == null) ? 1 : latest.getVersionNo() + 1;

    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);
    String versionId = IdGenerator.nextId();
    TeamVersionEntity versionEntity = new TeamVersionEntity();
    versionEntity.setId(versionId);
    versionEntity.setTeamId(teamId);
    versionEntity.setVersionNo(nextVersionNo);
    versionEntity.setSnapshot(buildSnapshotJson(team, present));
    versionEntity.setRemark(remark);
    versionEntity.setConfirmedBy(operatorUserId);
    versionEntity.setConfirmedAt(now);
    versionEntity.setIsDelete(0);
    versionEntity.setCreateBy(operatorUserId);
    versionEntity.setCreateTime(now);
    versionEntity.setUpdateBy(operatorUserId);
    versionEntity.setUpdateTime(now);
    versionMapper.insert(versionEntity);

    int currentTeamVersion = team.getVersion() == null ? 0 : team.getVersion();
    int updated =
        teamMapper.update(
            null,
            new UpdateWrapper<TeamEntity>()
                .eq(COL_ID, teamId)
                .eq(COL_VERSION, currentTeamVersion)
                .set(COL_CURRENT_VERSION_ID, versionId)
                .set(COL_VERSION, currentTeamVersion + 1));
    if (updated == 0) {
      throw new BizException(CommonErrorCode.COMMON_4090, "团队已被其他操作修改，请刷新后重试");
    }

    return toVersionDto(versionEntity);
  }

  /**
   * TM-031：查询团队配置版本历史列表（按版本号倒序）。
   *
   * @param teamId 团队 ID
   * @param operatorUserId 当前用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 版本列表
   */
  public List<TeamVersionDto> listVersions(
      String teamId, String operatorUserId, boolean superAdmin) {
    requireOperator(operatorUserId);
    TeamEntity team = requireTeamEntity(teamId);
    requireReadAccess(team, operatorUserId, superAdmin);

    List<TeamVersionEntity> versions =
        versionMapper.selectList(
            new LambdaQueryWrapper<TeamVersionEntity>()
                .eq(TeamVersionEntity::getTeamId, teamId)
                .orderByDesc(TeamVersionEntity::getVersionNo));
    if (versions == null || versions.isEmpty()) {
      return List.of();
    }
    return versions.stream().map(this::toVersionDto).toList();
  }

  /**
   * TM-031：查询指定版本详情（含完整快照）。
   *
   * @param teamId 团队 ID
   * @param versionId 版本 ID
   * @param operatorUserId 当前用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 版本详情
   */
  public TeamVersionDto getVersionDetail(
      String teamId, String versionId, String operatorUserId, boolean superAdmin) {
    requireOperator(operatorUserId);
    TeamEntity team = requireTeamEntity(teamId);
    requireReadAccess(team, operatorUserId, superAdmin);

    TeamVersionEntity version =
        versionMapper.selectOne(
            new LambdaQueryWrapper<TeamVersionEntity>()
                .eq(TeamVersionEntity::getTeamId, teamId)
                .eq(TeamVersionEntity::getId, versionId));
    if (version == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "团队版本不存在: " + versionId);
    }
    return toVersionDto(version);
  }

  // ==================== 跨模块事件监听 ====================

  /**
   * 监听 {@code project} 模块成员移除事件，级联将该用户移出该项目下所有未归档团队。
   *
   * @param event 项目成员移除领域事件
   */
  @EventListener
  @Transactional(rollbackFor = Exception.class)
  public void onProjectMemberRemoved(ProjectMemberRemovedEvent event) {
    if (event == null) {
      return;
    }
    List<TeamEntity> projectTeams =
        teamMapper.selectList(
            new LambdaQueryWrapper<TeamEntity>()
                .eq(TeamEntity::getProjectId, event.projectId())
                .ne(TeamEntity::getStatus, TeamStatus.ARCHIVED.name()));
    if (projectTeams == null || projectTeams.isEmpty()) {
      return;
    }

    LocalDateTime removedAt = LocalDateTime.now(BEIJING_ZONE);
    for (TeamEntity team : projectTeams) {
      TeamMemberEntity member =
          memberMapper.selectOne(
              new LambdaQueryWrapper<TeamMemberEntity>()
                  .eq(TeamMemberEntity::getTeamId, team.getId())
                  .eq(TeamMemberEntity::getMemberType, TeamMemberType.HUMAN.name())
                  .eq(TeamMemberEntity::getUserId, event.removedUserId())
                  .in(TeamMemberEntity::getStatus, PRESENT_STATUSES));
      if (member == null) {
        continue;
      }
      memberMapper.update(
          null,
          new UpdateWrapper<TeamMemberEntity>()
              .eq(COL_ID, member.getId())
              .set(COL_STATUS, TeamMemberStatus.REMOVED.name())
              .set(COL_IS_LEADER, false)
              .set(COL_REMOVED_AT, removedAt));
      eventPublisher.publishEvent(
          TeamMemberRemovedEvent.of(
              team.getId(),
              event.projectId(),
              member.getId(),
              member.getMemberType(),
              member.getUserId(),
              null,
              event.operatorUserId(),
              REMOVE_REASON_PROJECT_MEMBER_REMOVED));
    }
  }

  // ==================== OrgFacade 实现 ====================

  @Override
  public Optional<TeamSummaryDto> findTeamById(String teamId) {
    if (teamId == null || teamId.isBlank()) {
      return Optional.empty();
    }
    TeamEntity team = teamMapper.selectById(teamId);
    if (team == null) {
      return Optional.empty();
    }
    return Optional.of(toTeamDto(team, countPresentMembers(teamId)));
  }

  @Override
  @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
  public boolean lockActiveOwnership(String teamId, String userId) {
    return userId != null && userId.equals(teamMapper.lockActiveOwner(teamId));
  }

  @Override
  public TeamSummaryDto requireActiveTeam(String teamId) {
    TeamEntity team = requireTeamEntity(teamId);
    projectFacade.requireActiveProject(team.getProjectId());
    if (!TeamStatus.fromCode(team.getStatus()).isActive()) {
      throw new BizException(TeamsErrorCode.TEAM_4222, "团队未处于活跃状态，不允许执行该操作: " + teamId);
    }
    return toTeamDto(team, countPresentMembers(teamId));
  }

  @Override
  public List<TeamMemberDto> listActiveMembers(String teamId) {
    if (teamId == null || teamId.isBlank()) {
      return List.of();
    }
    List<TeamMemberEntity> active =
        memberMapper.selectList(
            new LambdaQueryWrapper<TeamMemberEntity>()
                .eq(TeamMemberEntity::getTeamId, teamId)
                .eq(TeamMemberEntity::getStatus, TeamMemberStatus.ACTIVE.name())
                .orderByAsc(TeamMemberEntity::getJoinedAt));
    if (active == null || active.isEmpty()) {
      return List.of();
    }
    return active.stream().map(this::toMemberDto).toList();
  }

  @Override
  public Optional<TeamMemberDto> findLeaderMember(String teamId) {
    if (teamId == null || teamId.isBlank()) {
      return Optional.empty();
    }
    TeamMemberEntity leader =
        memberMapper.selectOne(
            new LambdaQueryWrapper<TeamMemberEntity>()
                .eq(TeamMemberEntity::getTeamId, teamId)
                .eq(TeamMemberEntity::getLeader, true)
                .eq(TeamMemberEntity::getStatus, TeamMemberStatus.ACTIVE.name()));
    return Optional.ofNullable(leader).map(this::toMemberDto);
  }

  @Override
  public void requireContributor(String teamId, String userId) {
    TeamSummaryDto team = requireActiveTeam(teamId);
    if (!projectFacade.isContributor(team.projectId(), userId))
      throw new BizException(CommonErrorCode.COMMON_4030, "请联系工作空间负责人开通发言权限");
  }

  @Override
  public boolean isTeamMember(String teamId, String userId) {
    if (teamId == null || teamId.isBlank() || userId == null || userId.isBlank()) {
      return false;
    }
    Long count =
        memberMapper.selectCount(
            new LambdaQueryWrapper<TeamMemberEntity>()
                .eq(TeamMemberEntity::getTeamId, teamId)
                .eq(TeamMemberEntity::getMemberType, TeamMemberType.HUMAN.name())
                .eq(TeamMemberEntity::getUserId, userId)
                .eq(TeamMemberEntity::getStatus, TeamMemberStatus.ACTIVE.name()));
    return count != null && count > 0;
  }

  @Override
  public Optional<TeamMemberDto> findMemberById(String teamId, String memberId) {
    if (teamId == null || teamId.isBlank() || memberId == null || memberId.isBlank()) {
      return Optional.empty();
    }
    TeamMemberEntity entity =
        memberMapper.selectOne(
            new LambdaQueryWrapper<TeamMemberEntity>()
                .eq(TeamMemberEntity::getTeamId, teamId)
                .eq(TeamMemberEntity::getId, memberId));
    return Optional.ofNullable(entity).map(this::toMemberDto);
  }

  @Override
  public Optional<TeamMemberDto> findHumanMember(String teamId, String userId) {
    if (teamId == null || teamId.isBlank() || userId == null || userId.isBlank()) {
      return Optional.empty();
    }
    TeamMemberEntity entity =
        memberMapper.selectOne(
            new LambdaQueryWrapper<TeamMemberEntity>()
                .eq(TeamMemberEntity::getTeamId, teamId)
                .eq(TeamMemberEntity::getMemberType, TeamMemberType.HUMAN.name())
                .eq(TeamMemberEntity::getUserId, userId)
                .in(TeamMemberEntity::getStatus, PRESENT_STATUSES));
    return Optional.ofNullable(entity).map(this::toMemberDto);
  }

  @Override
  public List<String> activeTeamIds(String userId) {
    return memberMapper
        .selectList(
            new LambdaQueryWrapper<TeamMemberEntity>()
                .eq(TeamMemberEntity::getMemberType, TeamMemberType.HUMAN.name())
                .eq(TeamMemberEntity::getUserId, userId)
                .eq(TeamMemberEntity::getStatus, "ACTIVE"))
        .stream()
        .map(TeamMemberEntity::getTeamId)
        .distinct()
        .sorted()
        .toList();
  }

  // ==================== 内部辅助方法 ====================

  private void requireOperator(String operatorUserId) {
    if (operatorUserId == null || operatorUserId.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4010, "未识别的操作主体");
    }
  }

  private TeamEntity requireTeamEntity(String teamId) {
    if (teamId == null || teamId.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "团队 ID 不能为空");
    }
    TeamEntity team = teamMapper.selectById(teamId);
    if (team == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "团队不存在: " + teamId);
    }
    return team;
  }

  private TeamMemberEntity requireMemberEntity(String teamId, String memberId) {
    if (memberId == null || memberId.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "成员 ID 不能为空");
    }
    TeamMemberEntity entity =
        memberMapper.selectOne(
            new LambdaQueryWrapper<TeamMemberEntity>()
                .eq(TeamMemberEntity::getTeamId, teamId)
                .eq(TeamMemberEntity::getId, memberId));
    if (entity == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "团队成员不存在: " + memberId);
    }
    return entity;
  }

  private TeamMemberEntity requirePresentMemberEntity(String teamId, String memberId) {
    TeamMemberEntity entity = requireMemberEntity(teamId, memberId);
    if (!TeamMemberStatus.fromCode(entity.getStatus()).isPresent()) {
      throw new BizException(CommonErrorCode.COMMON_4040, "团队成员已被移除: " + memberId);
    }
    return entity;
  }

  private void requireReadAccess(TeamEntity team, String operatorUserId, boolean superAdmin) {
    if (team.getDirectAgentId() != null) {
      if (team.getOwnerUserId().equals(operatorUserId)
          && isTeamMember(team.getId(), operatorUserId)) return;
      throw new BizException(CommonErrorCode.COMMON_4030);
    }
    if (superAdmin) {
      return;
    }
    if (isTeamMember(team.getId(), operatorUserId)) {
      return;
    }
    if (projectFacade.isProjectMember(team.getProjectId(), operatorUserId)) {
      return;
    }
    throw new BizException(CommonErrorCode.COMMON_4030, "无权访问该团队");
  }

  private TeamMemberEntity requireTeamManagePermission(
      String teamId, String operatorUserId, boolean superAdmin) {
    TeamMemberEntity member = findActiveHumanMemberEntity(teamId, operatorUserId);
    if (superAdmin) {
      return member;
    }
    if (member == null
        || member.getTeamRole() == null
        || !TeamMemberRole.fromCode(member.getTeamRole()).canManageTeam()) {
      throw new BizException(CommonErrorCode.COMMON_4030, "仅团队 OWNER 或 ADMIN 可执行该管理操作");
    }
    return member;
  }

  private void requireTeamOwnerPermission(
      String teamId, String operatorUserId, boolean superAdmin) {
    if (superAdmin) {
      return;
    }
    TeamMemberEntity member = findActiveHumanMemberEntity(teamId, operatorUserId);
    if (member == null
        || member.getTeamRole() == null
        || !TeamMemberRole.fromCode(member.getTeamRole()).isOwner()) {
      throw new BizException(CommonErrorCode.COMMON_4030, "仅团队 OWNER 可执行该操作");
    }
  }

  private TeamMemberEntity findActiveHumanMemberEntity(String teamId, String userId) {
    return memberMapper.selectOne(
        new LambdaQueryWrapper<TeamMemberEntity>()
            .eq(TeamMemberEntity::getTeamId, teamId)
            .eq(TeamMemberEntity::getMemberType, TeamMemberType.HUMAN.name())
            .eq(TeamMemberEntity::getUserId, userId)
            .eq(TeamMemberEntity::getStatus, TeamMemberStatus.ACTIVE.name()));
  }

  private List<TeamMemberEntity> listPresentMemberEntities(String teamId) {
    List<TeamMemberEntity> list =
        memberMapper.selectList(
            new LambdaQueryWrapper<TeamMemberEntity>()
                .eq(TeamMemberEntity::getTeamId, teamId)
                .in(TeamMemberEntity::getStatus, PRESENT_STATUSES)
                .orderByAsc(TeamMemberEntity::getJoinedAt, TeamMemberEntity::getId));
    return list == null ? List.of() : list;
  }

  private long countPresentMembers(String teamId) {
    Long count =
        memberMapper.selectCount(
            new LambdaQueryWrapper<TeamMemberEntity>()
                .eq(TeamMemberEntity::getTeamId, teamId)
                .in(TeamMemberEntity::getStatus, PRESENT_STATUSES));
    return count == null ? 0L : count;
  }

  private long countActiveOwners(String teamId) {
    Long count =
        memberMapper.selectCount(
            new LambdaQueryWrapper<TeamMemberEntity>()
                .eq(TeamMemberEntity::getTeamId, teamId)
                .eq(TeamMemberEntity::getMemberType, TeamMemberType.HUMAN.name())
                .eq(TeamMemberEntity::getTeamRole, TeamMemberRole.OWNER.name())
                .eq(TeamMemberEntity::getStatus, TeamMemberStatus.ACTIVE.name()));
    return count == null ? 0L : count;
  }

  private static boolean matchesKeyword(TeamEntity team, String lowerKeyword) {
    if (team.getName() != null && team.getName().toLowerCase(Locale.ROOT).contains(lowerKeyword)) {
      return true;
    }
    return team.getDescription() != null
        && team.getDescription().toLowerCase(Locale.ROOT).contains(lowerKeyword);
  }

  private List<MemberSnapshot> toMemberSnapshots(List<TeamMemberEntity> entities) {
    return entities.stream()
        .map(
            m ->
                new MemberSnapshot(
                    m.getId(),
                    TeamMemberType.fromCode(m.getMemberType()),
                    m.getUserId(),
                    m.getAgentDefinitionId(),
                    m.getDisplayName(),
                    TeamMemberRole.fromCode(m.getTeamRole()),
                    Boolean.TRUE.equals(m.getLeader()),
                    m.getResponsibility(),
                    TeamMemberStatus.fromCode(m.getStatus())))
        .toList();
  }

  @Override
  public boolean matchesConfirmedVersion(String teamId, String versionId) {
    var team = requireTeamEntity(teamId);
    if (!versionId.equals(team.getCurrentVersionId())) return false;
    var version = versionMapper.selectById(versionId);
    var members = listPresentMemberEntities(teamId);
    return version != null
        && teamId.equals(version.getTeamId())
        && version.getConfirmedAt() != null
        && TeamDomainRules.validateTeamConfiguration(
                team.getCollabDefinitionId(), toMemberSnapshots(members))
            .valid()
        && objectMapper
            .readTree(version.getSnapshot())
            .equals(objectMapper.readTree(buildSnapshotJson(team, members)));
  }

  private String buildSnapshotJson(TeamEntity team, List<TeamMemberEntity> members) {
    Map<String, Object> root = new LinkedHashMap<>();
    Map<String, Object> teamNode = new LinkedHashMap<>();
    teamNode.put("id", team.getId());
    teamNode.put("name", team.getName());
    teamNode.put("projectId", team.getProjectId());
    root.put("team", teamNode);
    root.put("collabDefinitionId", team.getCollabDefinitionId());

    List<Map<String, Object>> memberNodes = new ArrayList<>();
    for (TeamMemberEntity m : members) {
      Map<String, Object> node = new HashMap<>();
      node.put("memberId", m.getId());
      node.put("type", m.getMemberType());
      node.put("userId", m.getUserId());
      node.put("agentDefinitionId", m.getAgentDefinitionId());
      node.put("displayName", m.getDisplayName());
      node.put("teamRole", m.getTeamRole());
      node.put("isLeader", Boolean.TRUE.equals(m.getLeader()));
      node.put("responsibility", m.getResponsibility());
      node.put("status", m.getStatus());
      memberNodes.add(node);
    }
    root.put("members", memberNodes);
    return objectMapper.writeValueAsString(root);
  }

  private TeamSummaryDto toTeamDto(TeamEntity entity, long memberCount) {
    return new TeamSummaryDto(
        entity.getId(),
        entity.getProjectId(),
        entity.getName(),
        entity.getDescription(),
        entity.getIcon(),
        entity.getStatus(),
        entity.getOwnerUserId(),
        entity.getCurrentVersionId(),
        entity.getCollabDefinitionId(),
        entity.getDefaultConversationId(),
        Boolean.TRUE.equals(entity.getHasRun()),
        entity.getArchivedAt(),
        entity.getVersion(),
        memberCount,
        entity.getCreateTime(),
        entity.getUpdateTime(),
        entity.getClientKey(),
        entity.getDirectAgentId());
  }

  private TeamMemberDto toMemberDto(TeamMemberEntity entity) {
    return new TeamMemberDto(
        entity.getId(),
        entity.getTeamId(),
        entity.getMemberType(),
        entity.getUserId(),
        entity.getAgentDefinitionId(),
        entity.getDisplayName(),
        entity.getTeamRole(),
        Boolean.TRUE.equals(entity.getLeader()),
        entity.getResponsibility(),
        entity.getStatus(),
        entity.getJoinedAt(),
        entity.getRemovedAt(),
        entity.getVersion());
  }

  private TeamVersionDto toVersionDto(TeamVersionEntity entity) {
    return new TeamVersionDto(
        entity.getId(),
        entity.getTeamId(),
        entity.getVersionNo() == null ? 0 : entity.getVersionNo(),
        entity.getSnapshot(),
        entity.getRemark(),
        entity.getConfirmedBy(),
        entity.getConfirmedAt(),
        entity.getConfirmedAt() != null);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public void bindWorkflow(String teamId, String definitionId, String actor, int expectedVersion) {
    int changed =
        teamMapper.update(
            null,
            new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<TeamEntity>()
                .eq(TeamEntity::getId, teamId)
                .eq(TeamEntity::getVersion, expectedVersion)
                .eq(TeamEntity::getOwnerUserId, actor)
                .eq(TeamEntity::getStatus, "ACTIVE")
                .set(TeamEntity::getCollabDefinitionId, definitionId)
                .set(TeamEntity::getVersion, expectedVersion + 1)
                .set(TeamEntity::getUpdateBy, actor)
                .set(TeamEntity::getUpdateTime, java.time.LocalDateTime.now()));
    if (changed != 1) throw new BizException(CommonErrorCode.COMMON_4090, "团队已变更，请刷新后重试");
  }

  @Override
  public List<String> projectTeamIds(String projectId) {
    return teamMapper
        .selectList(
            new LambdaQueryWrapper<TeamEntity>()
                .select(TeamEntity::getId)
                .eq(TeamEntity::getProjectId, projectId))
        .stream()
        .map(TeamEntity::getId)
        .toList();
  }

  @Override
  public List<TeamSummaryDto> allTeams() {
    return teamMapper
        .selectList(
            new LambdaQueryWrapper<TeamEntity>()
                .isNull(TeamEntity::getDirectAgentId)
                .orderByDesc(TeamEntity::getCreateTime))
        .stream()
        .map(t -> toTeamDto(t, countPresentMembers(t.getId())))
        .toList();
  }
}

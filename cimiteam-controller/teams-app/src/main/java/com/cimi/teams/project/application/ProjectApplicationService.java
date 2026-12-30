package com.cimi.teams.project.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.project.api.ProjectActiveTeamProvider;
import com.cimi.teams.project.api.ProjectArchivedEvent;
import com.cimi.teams.project.api.ProjectFacade;
import com.cimi.teams.project.api.ProjectMemberDto;
import com.cimi.teams.project.api.ProjectMemberRemovedEvent;
import com.cimi.teams.project.api.ProjectSummaryDto;
import com.cimi.teams.project.domain.ProjectDomainRules;
import com.cimi.teams.project.domain.ProjectMemberRole;
import com.cimi.teams.project.domain.ProjectStatus;
import com.cimi.teams.project.infrastructure.ProjectEntity;
import com.cimi.teams.project.infrastructure.ProjectMapper;
import com.cimi.teams.project.infrastructure.ProjectMemberEntity;
import com.cimi.teams.project.infrastructure.ProjectMemberMapper;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目与项目成员管理应用服务（PRJ-001 ~ PRJ-008）。
 *
 * <p>同时实现对外契约 {@link ProjectFacade}，负责事务边界控制、项目级权限校验、领域规则执行以及 领域事件（{@link
 * ProjectArchivedEvent}、{@link ProjectMemberRemovedEvent}）发布。
 */
@Service
public class ProjectApplicationService implements ProjectFacade {

  private static final ZoneId BEIJING_ZONE = ZoneId.of("Asia/Shanghai");
  private static final String COL_ID = "id";
  private static final String COL_VERSION = "version";
  private static final String COL_STATUS = "status";
  private static final String COL_ARCHIVED_AT = "archived_at";

  private final ProjectMapper projectMapper;
  private final ProjectMemberMapper memberMapper;
  private final ApplicationEventPublisher eventPublisher;
  private final ProjectActiveTeamProvider activeTeamProvider;

  /**
   * Spring 容器自动注入构造方法。
   *
   * @param projectMapper 项目 Mapper
   * @param memberMapper 项目成员 Mapper
   * @param eventPublisher Spring 应用事件发布器
   * @param activeTeamProvider 可选的项目团队数查询扩展点
   */
  @Autowired
  public ProjectApplicationService(
      ProjectMapper projectMapper,
      ProjectMemberMapper memberMapper,
      ApplicationEventPublisher eventPublisher,
      ObjectProvider<ProjectActiveTeamProvider> activeTeamProvider) {
    this(projectMapper, memberMapper, eventPublisher, activeTeamProvider.getIfAvailable());
  }

  /**
   * 显式依赖构造方法（便于单元测试直接注入替身对象）。
   *
   * @param projectMapper 项目 Mapper
   * @param memberMapper 项目成员 Mapper
   * @param eventPublisher 应用事件发布器
   * @param activeTeamProvider 可选的项目团队数查询扩展点
   */
  ProjectApplicationService(
      ProjectMapper projectMapper,
      ProjectMemberMapper memberMapper,
      ApplicationEventPublisher eventPublisher,
      ProjectActiveTeamProvider activeTeamProvider) {
    this.projectMapper = Objects.requireNonNull(projectMapper, "projectMapper must not be null");
    this.memberMapper = Objects.requireNonNull(memberMapper, "memberMapper must not be null");
    this.eventPublisher = Objects.requireNonNull(eventPublisher, "eventPublisher must not be null");
    this.activeTeamProvider = activeTeamProvider;
  }

  /**
   * PRJ-001：新建项目，并自动将创建人添加为项目 {@code OWNER}。
   *
   * @param operatorUserId 创建人用户 ID
   * @param command 新建项目命令
   * @return 新建后的项目摘要
   */
  @Transactional(rollbackFor = Exception.class)
  public ProjectSummaryDto createProject(String operatorUserId, CreateProjectCommand command) {
    requireOperator(operatorUserId);
    if (command == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "创建项目参数不能为空");
    }
    String normalizedCode = ProjectDomainRules.normalizeAndValidateCode(command.code());
    String validatedName = ProjectDomainRules.validateName(command.name());
    ProjectDomainRules.validateDescription(command.description());

    Long duplicateCount =
        projectMapper.selectCount(
            new LambdaQueryWrapper<ProjectEntity>().eq(ProjectEntity::getCode, normalizedCode));
    if (duplicateCount != null && duplicateCount > 0) {
      throw new BizException(CommonErrorCode.COMMON_4091, "项目编码已存在: " + normalizedCode);
    }

    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);
    ProjectEntity project = new ProjectEntity();
    project.setId(IdGenerator.nextId());
    project.setCode(normalizedCode);
    project.setName(validatedName);
    project.setDescription(command.description());
    project.setOwnerUserId(operatorUserId);
    project.setStatus(ProjectStatus.ACTIVE.name());
    project.setExternalRef(command.externalRef());
    project.setVersion(0);
    project.setCreateTime(now);
    project.setUpdateTime(now);
    projectMapper.insert(project);

    ProjectMemberEntity ownerMember = new ProjectMemberEntity();
    ownerMember.setId(IdGenerator.nextId());
    ownerMember.setProjectId(project.getId());
    ownerMember.setUserId(operatorUserId);
    ownerMember.setRole(ProjectMemberRole.OWNER.name());
    ownerMember.setJoinedAt(now);
    memberMapper.insert(ownerMember);

    return toSummaryDto(project, ProjectMemberRole.OWNER.name(), 0L);
  }

  /**
   * PRJ-003：查询当前用户参与的项目列表，支持按状态和关键词筛选。
   *
   * @param userId 当前用户 ID
   * @param query 查询条件
   * @return 我参与的项目列表
   */
  @Transactional(readOnly = true)
  public List<ProjectSummaryDto> listMyProjects(String userId, ProjectListQuery query) {
    requireOperator(userId);
    List<ProjectMemberEntity> memberships =
        memberMapper.selectList(
            new LambdaQueryWrapper<ProjectMemberEntity>()
                .eq(ProjectMemberEntity::getUserId, userId));
    if (memberships == null || memberships.isEmpty()) {
      return List.of();
    }

    Map<String, String> roleByProjectId = new HashMap<>(memberships.size());
    List<String> projectIds = new ArrayList<>(memberships.size());
    for (ProjectMemberEntity membership : memberships) {
      roleByProjectId.put(membership.getProjectId(), membership.getRole());
      projectIds.add(membership.getProjectId());
    }

    LambdaQueryWrapper<ProjectEntity> wrapper =
        new LambdaQueryWrapper<ProjectEntity>().in(ProjectEntity::getId, projectIds);
    if (query != null && query.status() != null && !query.status().isBlank()) {
      ProjectStatus statusFilter = ProjectStatus.fromCode(query.status());
      wrapper.eq(ProjectEntity::getStatus, statusFilter.name());
    }
    if (query != null && query.keyword() != null && !query.keyword().isBlank()) {
      String keyword = query.keyword().trim();
      wrapper.and(
          w -> w.like(ProjectEntity::getName, keyword).or().like(ProjectEntity::getCode, keyword));
    }
    wrapper.orderByDesc(ProjectEntity::getCreateTime).orderByAsc(ProjectEntity::getId);

    List<ProjectEntity> projects = projectMapper.selectList(wrapper);
    if (projects == null || projects.isEmpty()) {
      return List.of();
    }

    List<ProjectSummaryDto> result = new ArrayList<>(projects.size());
    for (ProjectEntity project : projects) {
      String myRole = roleByProjectId.get(project.getId());
      result.add(toSummaryDto(project, myRole, countTeams(project.getId())));
    }
    return result;
  }

  /**
   * PRJ-004：查询项目详情。
   *
   * @param projectId 项目 ID
   * @param operatorUserId 当前用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 项目详情摘要
   */
  @Transactional(readOnly = true)
  public ProjectSummaryDto getProjectDetail(
      String projectId, String operatorUserId, boolean superAdmin) {
    ProjectEntity project = requireProjectEntity(projectId);
    ProjectMemberEntity member = findMemberEntity(projectId, operatorUserId);
    if (!superAdmin && member == null) {
      throw new BizException(CommonErrorCode.COMMON_4030, "无权访问该项目");
    }
    String myRole = member == null ? null : member.getRole();
    return toSummaryDto(project, myRole, countTeams(projectId));
  }

  /**
   * PRJ-002：更新项目名称与描述（需要项目 OWNER / ADMIN 或超级管理员，且项目未归档）。
   *
   * @param projectId 项目 ID
   * @param operatorUserId 操作人用户 ID
   * @param superAdmin 是否平台超级管理员
   * @param command 更新命令
   * @return 更新后的项目摘要
   */
  @Transactional(rollbackFor = Exception.class)
  public ProjectSummaryDto updateProject(
      String projectId, String operatorUserId, boolean superAdmin, UpdateProjectCommand command) {
    requireOperator(operatorUserId);
    if (command == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "更新项目参数不能为空");
    }
    ProjectEntity project = requireProjectEntity(projectId);
    ProjectMemberEntity operatorMember =
        requireManagerAccess(projectId, operatorUserId, superAdmin);
    ProjectDomainRules.requireActive(ProjectStatus.fromCode(project.getStatus()), projectId);
    ProjectDomainRules.requireVersionMatch(project.getVersion(), command.expectedVersion());

    if (command.name() != null) {
      project.setName(ProjectDomainRules.validateName(command.name()));
    }
    if (command.description() != null) {
      ProjectDomainRules.validateDescription(command.description());
      project.setDescription(command.description());
    }

    if (command.discoverable() != null) project.setDiscoverable(command.discoverable());
    int updated = projectMapper.updateById(project);
    if (updated == 0) {
      throw new BizException(
          CommonErrorCode.COMMON_4090,
          "项目版本冲突，请刷新后重试",
          Map.of("currentVersion", project.getVersion() == null ? 0 : project.getVersion()));
    }

    if (Boolean.FALSE.equals(command.discoverable())) {
      projectMapper.cancelRequests(projectId, null, operatorUserId);
    }
    String myRole = operatorMember == null ? null : operatorMember.getRole();
    return toSummaryDto(project, myRole, countTeams(projectId));
  }

  @Transactional
  public ProjectSummaryDto setEnabled(String id, String user, int version, boolean enabled) {
    ProjectEntity project = requireProjectEntity(id);
    ProjectMemberEntity manager = requireManagerAccess(id, user, false);
    ProjectDomainRules.requireVersionMatch(project.getVersion(), version);
    if (ProjectStatus.fromCode(project.getStatus()).isArchived()) {
      throw new BizException(CommonErrorCode.COMMON_4221, "请先恢复已归档的工作空间");
    }
    String next = (enabled ? ProjectStatus.ACTIVE : ProjectStatus.DISABLED).name();
    if (!next.equals(project.getStatus())) {
      project.setStatus(next);
      if (projectMapper.updateById(project) != 1)
        throw new BizException(CommonErrorCode.COMMON_4090);
    }
    if (!enabled) projectMapper.cancelRequests(id, null, user);
    return toSummaryDto(project, manager.getRole(), countTeams(id));
  }

  @Transactional
  public ProjectSummaryDto transferOwner(String id, String user, String target, int version) {
    ProjectEntity project = requireProjectEntity(id);
    ProjectMemberEntity owner = requireOwnerAccess(id, user, false);
    ProjectDomainRules.requireActive(ProjectStatus.fromCode(project.getStatus()), id);
    ProjectDomainRules.requireVersionMatch(project.getVersion(), version);
    ProjectMemberEntity successor = findMemberEntity(id, target);
    if (!user.equals(project.getOwnerUserId())
        || user.equals(target)
        || successor == null
        || ProjectMemberRole.VIEWER.name().equals(successor.getRole())) {
      throw new BizException(CommonErrorCode.COMMON_4221, "请由工作空间负责人交接给其他有效成员");
    }
    project.setOwnerUserId(target);
    owner.setRole(ProjectMemberRole.ADMIN.name());
    successor.setRole(ProjectMemberRole.OWNER.name());
    owner.setPackManaged(false);
    successor.setPackManaged(false);
    if (projectMapper.updateById(project) != 1
        || memberMapper.updateById(successor) != 1
        || memberMapper.updateById(owner) != 1) throw new BizException(CommonErrorCode.COMMON_4090);
    return toSummaryDto(project, owner.getRole(), countTeams(id));
  }

  /**
   * PRJ-005：归档项目（需要项目 OWNER 或超级管理员，且项目下无启用中团队），并发布 {@link ProjectArchivedEvent}。
   *
   * @param projectId 项目 ID
   * @param operatorUserId 操作人用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 归档后的项目摘要
   */
  @Transactional(rollbackFor = Exception.class)
  public ProjectSummaryDto archiveProject(
      String projectId, String operatorUserId, boolean superAdmin) {
    requireOperator(operatorUserId);
    ProjectEntity project = requireProjectEntity(projectId);
    ProjectMemberEntity operatorMember = requireOwnerAccess(projectId, operatorUserId, superAdmin);

    long enabledTeamCount = countEnabledTeams(projectId);
    ProjectDomainRules.requireCanArchive(
        ProjectStatus.fromCode(project.getStatus()), enabledTeamCount);

    project.setStatus(ProjectStatus.ARCHIVED.name());
    project.setArchivedAt(LocalDateTime.now(BEIJING_ZONE));
    int updated = projectMapper.updateById(project);
    if (updated == 0) {
      throw new BizException(CommonErrorCode.COMMON_4090, "项目状态并发冲突，请重试");
    }

    projectMapper.cancelRequests(projectId, null, operatorUserId);
    eventPublisher.publishEvent(
        ProjectArchivedEvent.of(projectId, project.getCode(), operatorUserId));

    String myRole = operatorMember == null ? null : operatorMember.getRole();
    return toSummaryDto(project, myRole, countTeams(projectId));
  }

  /**
   * PRJ-005：取消归档项目（需要项目 OWNER 或超级管理员）。
   *
   * @param projectId 项目 ID
   * @param operatorUserId 操作人用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 恢复活跃后的项目摘要
   */
  @Transactional(rollbackFor = Exception.class)
  public ProjectSummaryDto unarchiveProject(
      String projectId, String operatorUserId, boolean superAdmin) {
    requireOperator(operatorUserId);
    ProjectEntity project = requireProjectEntity(projectId);
    ProjectMemberEntity operatorMember = requireOwnerAccess(projectId, operatorUserId, superAdmin);
    ProjectDomainRules.requireArchived(ProjectStatus.fromCode(project.getStatus()), projectId);

    int currentVersion = project.getVersion() == null ? 0 : project.getVersion();
    int nextVersion = currentVersion + 1;
    int updated =
        projectMapper.update(
            null,
            new UpdateWrapper<ProjectEntity>()
                .eq(COL_ID, projectId)
                .eq(COL_VERSION, currentVersion)
                .set(COL_STATUS, ProjectStatus.ACTIVE.name())
                .set(COL_ARCHIVED_AT, null)
                .set(COL_VERSION, nextVersion));
    if (updated == 0) {
      throw new BizException(CommonErrorCode.COMMON_4090, "项目状态并发冲突，请重试");
    }

    project.setStatus(ProjectStatus.ACTIVE.name());
    project.setArchivedAt(null);
    project.setVersion(nextVersion);

    String myRole = operatorMember == null ? null : operatorMember.getRole();
    return toSummaryDto(project, myRole, countTeams(projectId));
  }

  /**
   * PRJ-006：查询项目成员列表（需要项目成员或超级管理员）。
   *
   * @param projectId 项目 ID
   * @param operatorUserId 当前用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 项目成员列表
   */
  @Transactional(readOnly = true)
  public List<ProjectMemberDto> listMembers(
      String projectId, String operatorUserId, boolean superAdmin) {
    requireProjectEntity(projectId);
    if (!superAdmin && findMemberEntity(projectId, operatorUserId) == null) {
      throw new BizException(CommonErrorCode.COMMON_4030, "无权查看该项目成员");
    }
    List<ProjectMemberEntity> members =
        memberMapper.selectList(
            new LambdaQueryWrapper<ProjectMemberEntity>()
                .eq(ProjectMemberEntity::getProjectId, projectId)
                .orderByAsc(ProjectMemberEntity::getJoinedAt)
                .orderByAsc(ProjectMemberEntity::getId));
    if (members == null || members.isEmpty()) {
      return List.of();
    }
    List<ProjectMemberDto> result = new ArrayList<>(members.size());
    for (ProjectMemberEntity entity : members) {
      result.add(toMemberDto(entity));
    }
    return result;
  }

  /**
   * PRJ-006：批量添加项目成员（需要项目 OWNER / ADMIN 或超级管理员，且项目未归档）。
   *
   * @param projectId 项目 ID
   * @param operatorUserId 操作人用户 ID
   * @param superAdmin 是否平台超级管理员
   * @param items 待添加成员列表
   * @return 本次成功添加的成员列表
   */
  @Transactional(rollbackFor = Exception.class)
  public List<ProjectMemberDto> addMembers(
      String projectId,
      String operatorUserId,
      boolean superAdmin,
      List<AddProjectMemberItem> items) {
    requireOperator(operatorUserId);
    if (items == null || items.isEmpty()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "待添加成员列表不能为空");
    }
    ProjectEntity project = requireProjectEntity(projectId);
    ProjectMemberEntity operatorMember =
        requireManagerAccess(projectId, operatorUserId, superAdmin);
    ProjectDomainRules.requireActive(ProjectStatus.fromCode(project.getStatus()), projectId);

    boolean operatorIsOwner =
        superAdmin
            || (operatorMember != null
                && ProjectMemberRole.fromCode(operatorMember.getRole()).isOwner());

    Set<String> seenUserIds = new HashSet<>(items.size());
    List<ProjectMemberDto> added = new ArrayList<>(items.size());
    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);

    for (AddProjectMemberItem item : items) {
      if (item == null || item.userId() == null || item.userId().isBlank()) {
        throw new BizException(CommonErrorCode.COMMON_4000, "成员 userId 不能为空");
      }
      String targetUserId = item.userId().trim();
      if (!seenUserIds.add(targetUserId)) {
        throw new BizException(CommonErrorCode.COMMON_4091, "请求中存在重复用户: " + targetUserId);
      }

      ProjectMemberRole role =
          (item.role() == null || item.role().isBlank())
              ? ProjectMemberRole.MEMBER
              : ProjectMemberRole.fromCode(item.role());
      if (role.isOwner() && !operatorIsOwner) {
        throw new BizException(CommonErrorCode.COMMON_4030, "仅项目 OWNER 可添加新的 OWNER");
      }

      Long existingCount =
          memberMapper.selectCount(
              new LambdaQueryWrapper<ProjectMemberEntity>()
                  .eq(ProjectMemberEntity::getProjectId, projectId)
                  .eq(ProjectMemberEntity::getUserId, targetUserId));
      if (existingCount != null && existingCount > 0) {
        throw new BizException(CommonErrorCode.COMMON_4091, "用户已是项目成员: " + targetUserId);
      }

      ProjectMemberEntity entity = new ProjectMemberEntity();
      entity.setId(IdGenerator.nextId());
      entity.setProjectId(projectId);
      entity.setUserId(targetUserId);
      entity.setRole(role.name());
      entity.setJoinedAt(now);
      memberMapper.insert(entity);
      projectMapper.cancelRequests(projectId, targetUserId, operatorUserId);
      added.add(toMemberDto(entity));
    }
    return added;
  }

  /**
   * PRJ-008：修改项目成员角色（需要项目 OWNER 或超级管理员，且禁止降级最后一名 OWNER）。
   *
   * @param projectId 项目 ID
   * @param targetUserId 目标成员用户 ID
   * @param newRoleCode 新角色编码
   * @param operatorUserId 操作人用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 更新后的成员信息
   */
  @Transactional(rollbackFor = Exception.class)
  public ProjectMemberDto updateMemberRole(
      String projectId,
      String targetUserId,
      String newRoleCode,
      String operatorUserId,
      boolean superAdmin) {
    requireOperator(operatorUserId);
    ProjectEntity project = requireProjectEntity(projectId);
    requireOwnerAccess(projectId, operatorUserId, superAdmin);
    ProjectDomainRules.requireActive(ProjectStatus.fromCode(project.getStatus()), projectId);

    ProjectMemberRole newRole = ProjectMemberRole.fromCode(newRoleCode);
    ProjectMemberEntity target = findMemberEntity(projectId, targetUserId);
    if (target == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "项目成员不存在: " + targetUserId);
    }

    ProjectMemberRole currentRole = ProjectMemberRole.fromCode(target.getRole());
    if (currentRole.isOwner() && !newRole.isOwner()) {
      long ownerCount = countOwners(projectId);
      ProjectDomainRules.requireRemainingOwnerOnRoleChange(currentRole, newRole, ownerCount);
    }

    if (currentRole != newRole) target.setPackManaged(false);
    target.setRole(newRole.name());
    memberMapper.updateById(target);
    return toMemberDto(target);
  }

  /**
   * PRJ-007：移除项目成员（禁止移除最后一名 OWNER），并发布 {@link ProjectMemberRemovedEvent} 供 {@code org} 级联移出团队。
   *
   * @param projectId 项目 ID
   * @param targetUserId 被移除的用户 ID
   * @param operatorUserId 操作人用户 ID
   * @param superAdmin 是否平台超级管理员
   */
  @Transactional(rollbackFor = Exception.class)
  public void removeMember(
      String projectId, String targetUserId, String operatorUserId, boolean superAdmin) {
    requireOperator(operatorUserId);
    ProjectEntity project = requireProjectEntity(projectId);
    ProjectMemberEntity operatorMember =
        requireManagerAccess(projectId, operatorUserId, superAdmin);
    ProjectDomainRules.requireActive(ProjectStatus.fromCode(project.getStatus()), projectId);

    ProjectMemberEntity target = findMemberEntity(projectId, targetUserId);
    if (target == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "项目成员不存在: " + targetUserId);
    }

    ProjectMemberRole targetRole = ProjectMemberRole.fromCode(target.getRole());
    boolean operatorIsOwner =
        superAdmin
            || (operatorMember != null
                && ProjectMemberRole.fromCode(operatorMember.getRole()).isOwner());
    if (targetRole.isOwner() && !operatorIsOwner) {
      throw new BizException(CommonErrorCode.COMMON_4030, "仅项目 OWNER 可移除 OWNER 成员");
    }
    if (targetRole.isOwner()) {
      long ownerCount = countOwners(projectId);
      ProjectDomainRules.requireRemainingOwnerOnRemoval(targetRole, ownerCount);
    }

    memberMapper.deleteById(target.getId());
    eventPublisher.publishEvent(
        ProjectMemberRemovedEvent.of(projectId, targetUserId, operatorUserId));
  }

  // ---- ProjectFacade 对外契约实现 ----

  @Override
  @Transactional(readOnly = true)
  public Optional<ProjectSummaryDto> findById(String projectId) {
    if (projectId == null || projectId.isBlank()) {
      return Optional.empty();
    }
    ProjectEntity entity = projectMapper.selectById(projectId);
    if (entity == null) {
      return Optional.empty();
    }
    return Optional.of(toSummaryDto(entity, null, countTeams(projectId)));
  }

  @Override
  @Transactional(readOnly = true)
  public ProjectSummaryDto requireActiveProject(String projectId) {
    ProjectEntity entity = requireProjectEntity(projectId);
    ProjectDomainRules.requireActive(ProjectStatus.fromCode(entity.getStatus()), projectId);
    return toSummaryDto(entity, null, countTeams(projectId));
  }

  @Override
  @Transactional(readOnly = true)
  public boolean isProjectMember(String projectId, String userId) {
    if (projectId == null || projectId.isBlank() || userId == null || userId.isBlank()) {
      return false;
    }
    return findMemberEntity(projectId, userId) != null;
  }

  @Override
  @Transactional(readOnly = true)
  public boolean isContributor(String projectId, String userId) {
    ProjectMemberEntity member = findMemberEntity(projectId, userId);
    return member != null
        && ProjectMemberRole.fromCode(member.getRole()) != ProjectMemberRole.VIEWER;
  }

  @Override
  @Transactional
  public void acceptInvitation(String projectId, String userId, String role, String invitedBy) {
    addMembers(projectId, invitedBy, false, List.of(new AddProjectMemberItem(userId, role)));
  }

  @Override
  @Transactional(readOnly = true)
  public boolean hasProjectAdminRole(String projectId, String userId) {
    if (projectId == null || projectId.isBlank() || userId == null || userId.isBlank()) {
      return false;
    }
    ProjectMemberEntity member = findMemberEntity(projectId, userId);
    if (member == null || member.getRole() == null) {
      return false;
    }
    return ProjectMemberRole.fromCode(member.getRole()).canManageProject();
  }

  // ---- 内部辅助方法 ----

  private static void requireOperator(String operatorUserId) {
    if (operatorUserId == null || operatorUserId.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4010, "未识别当前操作用户");
    }
  }

  private ProjectEntity requireProjectEntity(String projectId) {
    if (projectId == null || projectId.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4040, "项目不存在");
    }
    ProjectEntity entity = projectMapper.selectById(projectId);
    if (entity == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "项目不存在: " + projectId);
    }
    return entity;
  }

  private ProjectMemberEntity findMemberEntity(String projectId, String userId) {
    if (userId == null || userId.isBlank()) {
      return null;
    }
    return memberMapper.selectOne(
        new LambdaQueryWrapper<ProjectMemberEntity>()
            .eq(ProjectMemberEntity::getProjectId, projectId)
            .eq(ProjectMemberEntity::getUserId, userId));
  }

  private ProjectMemberEntity requireManagerAccess(
      String projectId, String operatorUserId, boolean superAdmin) {
    ProjectMemberEntity member = findMemberEntity(projectId, operatorUserId);
    if (superAdmin) {
      return member;
    }
    if (member == null || !ProjectMemberRole.fromCode(member.getRole()).canManageProject()) {
      throw new BizException(CommonErrorCode.COMMON_4030, "需要项目 OWNER 或 ADMIN 权限");
    }
    return member;
  }

  private ProjectMemberEntity requireOwnerAccess(
      String projectId, String operatorUserId, boolean superAdmin) {
    ProjectMemberEntity member = findMemberEntity(projectId, operatorUserId);
    if (superAdmin) {
      return member;
    }
    if (member == null || !ProjectMemberRole.fromCode(member.getRole()).isOwner()) {
      throw new BizException(CommonErrorCode.COMMON_4030, "需要项目 OWNER 权限");
    }
    return member;
  }

  private long countOwners(String projectId) {
    Long count =
        memberMapper.selectCount(
            new LambdaQueryWrapper<ProjectMemberEntity>()
                .eq(ProjectMemberEntity::getProjectId, projectId)
                .eq(ProjectMemberEntity::getRole, ProjectMemberRole.OWNER.name()));
    return count == null ? 0L : count;
  }

  private long countEnabledTeams(String projectId) {
    return activeTeamProvider == null ? 0L : activeTeamProvider.countEnabledTeams(projectId);
  }

  private long countTeams(String projectId) {
    return activeTeamProvider == null ? 0L : activeTeamProvider.countTeams(projectId);
  }

  private static ProjectSummaryDto toSummaryDto(
      ProjectEntity entity, String myRole, long teamCount) {
    return new ProjectSummaryDto(
        entity.getId(),
        entity.getCode(),
        entity.getName(),
        entity.getDescription(),
        entity.getOwnerUserId(),
        entity.getStatus(),
        myRole,
        teamCount,
        entity.getArchivedAt(),
        entity.getExternalRef(),
        entity.getCreateTime(),
        entity.getUpdateTime(),
        entity.getVersion(),
        entity.isDiscoverable());
  }

  private static ProjectMemberDto toMemberDto(ProjectMemberEntity entity) {
    return new ProjectMemberDto(
        entity.getId(),
        entity.getProjectId(),
        entity.getUserId(),
        entity.getRole(),
        entity.getJoinedAt());
  }
}

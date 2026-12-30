package com.cimi.teams.project.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.project.api.ProjectMemberDto;
import com.cimi.teams.project.api.ProjectSummaryDto;
import com.cimi.teams.project.application.AddProjectMemberItem;
import com.cimi.teams.project.application.CreateProjectCommand;
import com.cimi.teams.project.application.ProjectApplicationService;
import com.cimi.teams.project.application.ProjectListQuery;
import com.cimi.teams.project.application.UpdateProjectCommand;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 项目与项目成员管理 REST 控制器（{@code phase1-api.md §3}，PRJ-001 ~ PRJ-008）。
 *
 * <p>仅在进程启用 {@link TeamsRole#API} 角色时装配。
 */
@RestController
@RequestMapping("/api/v1/projects")
@ConditionalOnTeamsRole(TeamsRole.API)
public class ProjectController {

  private final ProjectApplicationService projectService;
  private final CurrentUserResolver currentUserResolver;

  /**
   * 构造项目管理控制器。
   *
   * @param projectService 项目应用服务
   * @param currentUserResolver 当前登录主体解析器
   */
  public ProjectController(
      ProjectApplicationService projectService, CurrentUserResolver currentUserResolver) {
    this.projectService = projectService;
    this.currentUserResolver = currentUserResolver;
  }

  /**
   * 新建项目，创建者自动成为项目 {@code OWNER}（PRJ-001）。
   *
   * @param request 新建项目请求体
   * @return 新建项目摘要
   */
  @PostMapping
  public ApiResponse<ProjectSummaryDto> createProject(
      @Valid @RequestBody CreateProjectRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    CreateProjectCommand command =
        new CreateProjectCommand(
            request.code(), request.name(), request.description(), request.externalRef());
    return ApiResponse.ok(projectService.createProject(principal.userId(), command));
  }

  /**
   * 查询我参与的项目列表（PRJ-003）。
   *
   * @param status 可选项目状态筛选
   * @param keyword 可选关键词筛选
   * @return 项目列表
   */
  @GetMapping
  public ApiResponse<List<ProjectSummaryDto>> listMyProjects(
      @RequestParam(name = "status", required = false) String status,
      @RequestParam(name = "keyword", required = false) String keyword) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        projectService.listMyProjects(principal.userId(), new ProjectListQuery(status, keyword)));
  }

  /**
   * 查询项目详情（PRJ-004）。
   *
   * @param projectId 项目 ID
   * @return 项目详情
   */
  @GetMapping("/{id}")
  public ApiResponse<ProjectSummaryDto> getProject(@PathVariable("id") String projectId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        projectService.getProjectDetail(projectId, principal.userId(), isSuperAdmin(principal)));
  }

  /**
   * 更新项目名称与描述（PRJ-002）。
   *
   * @param projectId 项目 ID
   * @param request 更新请求体
   * @return 更新后的项目详情
   */
  @PatchMapping("/{id}")
  public ApiResponse<ProjectSummaryDto> updateProject(
      @PathVariable("id") String projectId, @Valid @RequestBody UpdateProjectRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    UpdateProjectCommand command =
        new UpdateProjectCommand(
            request.name(),
            request.description(),
            request.expectedVersion(),
            request.discoverable());
    return ApiResponse.ok(
        projectService.updateProject(
            projectId, principal.userId(), isSuperAdmin(principal), command));
  }

  /**
   * 归档项目（PRJ-005）。
   *
   * @param projectId 项目 ID
   * @return 归档后的项目详情
   */
  @PostMapping("/{id}:archive")
  public ApiResponse<ProjectSummaryDto> archiveProject(@PathVariable("id") String projectId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        projectService.archiveProject(projectId, principal.userId(), isSuperAdmin(principal)));
  }

  /**
   * 取消归档项目（PRJ-005）。
   *
   * @param projectId 项目 ID
   * @return 恢复活跃后的项目详情
   */
  @PostMapping("/{id}:unarchive")
  public ApiResponse<ProjectSummaryDto> unarchiveProject(@PathVariable("id") String projectId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        projectService.unarchiveProject(projectId, principal.userId(), isSuperAdmin(principal)));
  }

  /**
   * 查询项目成员列表（PRJ-006）。
   *
   * @param projectId 项目 ID
   * @return 项目成员列表
   */
  @GetMapping("/{id}/members")
  public ApiResponse<List<ProjectMemberDto>> listMembers(@PathVariable("id") String projectId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        projectService.listMembers(projectId, principal.userId(), isSuperAdmin(principal)));
  }

  /**
   * 批量添加项目成员（PRJ-006）。
   *
   * @param projectId 项目 ID
   * @param request 批量添加成员请求体
   * @return 新增成功的成员列表
   */
  @PostMapping("/{id}/members")
  public ApiResponse<List<ProjectMemberDto>> addMembers(
      @PathVariable("id") String projectId, @Valid @RequestBody AddProjectMembersRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    List<AddProjectMemberItem> items =
        request.members().stream()
            .map(m -> new AddProjectMemberItem(m.userId(), m.role()))
            .toList();
    return ApiResponse.ok(
        projectService.addMembers(projectId, principal.userId(), isSuperAdmin(principal), items));
  }

  /**
   * 修改项目成员角色（PRJ-008）。
   *
   * @param projectId 项目 ID
   * @param targetUserId 目标成员用户 ID
   * @param request 角色变更请求体
   * @return 更新后的成员信息
   */
  @PatchMapping("/{id}/members/{userId}")
  public ApiResponse<ProjectMemberDto> updateMemberRole(
      @PathVariable("id") String projectId,
      @PathVariable("userId") String targetUserId,
      @Valid @RequestBody UpdateProjectMemberRoleRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        projectService.updateMemberRole(
            projectId, targetUserId, request.role(), principal.userId(), isSuperAdmin(principal)));
  }

  /**
   * 移除项目成员（PRJ-007）。
   *
   * @param projectId 项目 ID
   * @param targetUserId 被移除成员用户 ID
   * @return 空成功响应
   */
  @DeleteMapping("/{id}/members/{userId}")
  public ApiResponse<Void> removeMember(
      @PathVariable("id") String projectId, @PathVariable("userId") String targetUserId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    projectService.removeMember(
        projectId, targetUserId, principal.userId(), isSuperAdmin(principal));
    return ApiResponse.ok();
  }

  @PostMapping("/{id}:disable")
  public ApiResponse<ProjectSummaryDto> disable(
      @PathVariable("id") String id, @RequestParam("version") int version) {
    return ApiResponse.ok(
        projectService.setEnabled(
            id, currentUserResolver.requireCurrentUser().userId(), version, false));
  }

  @PostMapping("/{id}:enable")
  public ApiResponse<ProjectSummaryDto> enable(
      @PathVariable("id") String id, @RequestParam("version") int version) {
    return ApiResponse.ok(
        projectService.setEnabled(
            id, currentUserResolver.requireCurrentUser().userId(), version, true));
  }

  @PostMapping("/{id}:transfer-owner")
  public ApiResponse<ProjectSummaryDto> transferOwner(
      @PathVariable("id") String id,
      @RequestParam("userId") String target,
      @RequestParam("version") int version) {
    return ApiResponse.ok(
        projectService.transferOwner(
            id, currentUserResolver.requireCurrentUser().userId(), target, version));
  }

  private static boolean isSuperAdmin(TeamsPrincipal principal) {
    return principal.hasRole(TeamsPrincipal.ROLE_SUPER_ADMIN);
  }
}

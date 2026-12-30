package com.cimi.teams.org.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.org.api.RemoveTeamMemberResultDto;
import com.cimi.teams.org.api.TeamMemberDto;
import com.cimi.teams.org.api.TeamSummaryDto;
import com.cimi.teams.org.api.TeamValidationResponseDto;
import com.cimi.teams.org.api.TeamVersionDto;
import com.cimi.teams.org.application.AddTeamMemberItem;
import com.cimi.teams.org.application.CreateTeamCommand;
import com.cimi.teams.org.application.CreateTeamVersionCommand;
import com.cimi.teams.org.application.OrgApplicationService;
import com.cimi.teams.org.application.TeamListQuery;
import com.cimi.teams.org.application.UpdateTeamCommand;
import com.cimi.teams.org.application.UpdateTeamMemberCommand;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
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
 * 团队、成员与版本管理 REST 控制器（{@code phase1-api.md §4}）。
 *
 * <p>仅在进程启用 {@link TeamsRole#API} 角色时装配。
 */
@RestController
@RequestMapping("/api/v1/teams")
@ConditionalOnTeamsRole(TeamsRole.API)
public class TeamController {

  private final OrgApplicationService orgService;
  private final CurrentUserResolver currentUserResolver;

  /**
   * 构造团队管理控制器。
   *
   * @param orgService 团队应用服务
   * @param currentUserResolver 当前登录主体解析器
   */
  public TeamController(OrgApplicationService orgService, CurrentUserResolver currentUserResolver) {
    this.orgService = orgService;
    this.currentUserResolver = currentUserResolver;
  }

  /**
   * 新建团队并自动创建 v1 版本与创建人 OWNER 成员（TM-001）。
   *
   * @param request 新建团队请求体
   * @return 团队摘要
   */
  @PostMapping
  public ApiResponse<TeamSummaryDto> createTeam(@Valid @RequestBody CreateTeamRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    CreateTeamCommand command =
        new CreateTeamCommand(
            request.projectId(),
            request.name(),
            request.description(),
            request.icon(),
            request.collabDefinitionId(),
            request.clientKey());
    return ApiResponse.ok(
        orgService.createTeam(principal.userId(), isSuperAdmin(principal), command));
  }

  public record PersonalTeamRequest(
      @NotBlank @Size(max = 64) String projectId,
      @NotBlank @Size(max = 64) String agentDefinitionId,
      @NotBlank @Size(max = 64) String displayName) {}

  @PostMapping("/personal")
  public ApiResponse<TeamSummaryDto> personalTeam(@Valid @RequestBody PersonalTeamRequest request) {
    return ApiResponse.ok(
        orgService.personalTeam(
            currentUserResolver.requireCurrentUser().userId(), request.projectId(),
            request.agentDefinitionId(), request.displayName()));
  }

  /**
   * 查询团队列表（TM-005）。
   *
   * @param projectId 可选项目 ID
   * @param status 可选团队状态
   * @param scope 可选范围（{@code MINE/MANAGED/PROJECT}）
   * @param keyword 可选关键词
   * @return 团队列表
   */
  @GetMapping
  public ApiResponse<List<TeamSummaryDto>> listTeams(
      @RequestParam(name = "projectId", required = false) String projectId,
      @RequestParam(name = "status", required = false) String status,
      @RequestParam(name = "scope", required = false) String scope,
      @RequestParam(name = "keyword", required = false) String keyword) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        orgService.listTeams(
            principal.userId(),
            isSuperAdmin(principal),
            new TeamListQuery(projectId, status, scope, keyword)));
  }

  /**
   * 查询团队详情（TM-006）。
   *
   * @param teamId 团队 ID
   * @return 团队详情
   */
  @GetMapping("/{id}")
  public ApiResponse<TeamSummaryDto> getTeam(@PathVariable("id") String teamId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        orgService.getTeamDetail(teamId, principal.userId(), isSuperAdmin(principal)));
  }

  /**
   * 修改团队名称、描述与图标（TM-002）。
   *
   * @param teamId 团队 ID
   * @param request 更新请求体
   * @return 更新后的团队摘要
   */
  @PatchMapping("/{id}")
  public ApiResponse<TeamSummaryDto> updateTeam(
      @PathVariable("id") String teamId, @Valid @RequestBody UpdateTeamRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    UpdateTeamCommand command =
        new UpdateTeamCommand(
            request.name(), request.description(), request.icon(), request.expectedVersion());
    return ApiResponse.ok(
        orgService.updateTeam(teamId, principal.userId(), isSuperAdmin(principal), command));
  }

  /**
   * 删除从未运行过任务的团队（TM-011）。
   *
   * @param teamId 团队 ID
   * @return 空成功响应
   */
  @DeleteMapping("/{id}")
  public ApiResponse<Void> deleteTeam(@PathVariable("id") String teamId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    orgService.deleteTeam(teamId, principal.userId(), isSuperAdmin(principal));
    return ApiResponse.ok();
  }

  /**
   * 停用团队（TM-007）。
   *
   * @param teamId 团队 ID
   * @return 停用后的团队摘要
   */
  @PostMapping("/{id}:disable")
  public ApiResponse<TeamSummaryDto> disableTeam(@PathVariable("id") String teamId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        orgService.disableTeam(teamId, principal.userId(), isSuperAdmin(principal)));
  }

  /**
   * 重新启用已停用团队（TM-008）。
   *
   * @param teamId 团队 ID
   * @return 启用后的团队摘要
   */
  @PostMapping("/{id}:enable")
  public ApiResponse<TeamSummaryDto> enableTeam(@PathVariable("id") String teamId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        orgService.enableTeam(teamId, principal.userId(), isSuperAdmin(principal)));
  }

  /**
   * 归档团队（TM-009）。
   *
   * @param teamId 团队 ID
   * @return 归档后的团队摘要
   */
  @PostMapping("/{id}:archive")
  public ApiResponse<TeamSummaryDto> archiveTeam(@PathVariable("id") String teamId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        orgService.archiveTeam(teamId, principal.userId(), isSuperAdmin(principal)));
  }

  /**
   * 团队配置校验（TM-030）。
   *
   * @param teamId 团队 ID
   * @return 校验结果与问题列表
   */
  @PostMapping("/{id}:validate")
  public ApiResponse<TeamValidationResponseDto> validateTeam(@PathVariable("id") String teamId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        orgService.validateTeam(teamId, principal.userId(), isSuperAdmin(principal)));
  }

  /**
   * 确认并生成新的不可变配置版本（TM-031）。
   *
   * @param teamId 团队 ID
   * @param request 发布版本请求体（可选）
   * @return 新建版本 DTO
   */
  @PostMapping("/{id}/versions")
  public ApiResponse<TeamVersionDto> createVersion(
      @PathVariable("id") String teamId,
      @Valid @RequestBody(required = false) CreateTeamVersionRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    CreateTeamVersionCommand command =
        request == null
            ? new CreateTeamVersionCommand(null, null)
            : new CreateTeamVersionCommand(request.remark(), request.expectedVersion());
    return ApiResponse.ok(
        orgService.createVersion(teamId, principal.userId(), isSuperAdmin(principal), command));
  }

  /**
   * 查询团队版本列表（TM-031）。
   *
   * @param teamId 团队 ID
   * @return 版本列表
   */
  @GetMapping("/{id}/versions")
  public ApiResponse<List<TeamVersionDto>> listVersions(@PathVariable("id") String teamId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        orgService.listVersions(teamId, principal.userId(), isSuperAdmin(principal)));
  }

  /**
   * 查询团队指定版本详情（TM-031）。
   *
   * @param teamId 团队 ID
   * @param versionId 版本 ID
   * @return 版本详情
   */
  @GetMapping("/{id}/versions/{versionId}")
  public ApiResponse<TeamVersionDto> getVersion(
      @PathVariable("id") String teamId, @PathVariable("versionId") String versionId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        orgService.getVersionDetail(
            teamId, versionId, principal.userId(), isSuperAdmin(principal)));
  }

  /**
   * 查询团队成员列表（TM-027）。
   *
   * @param teamId 团队 ID
   * @param type 可选成员类型
   * @param status 可选成员状态
   * @return 成员列表
   */
  @GetMapping("/{id}/members")
  public ApiResponse<List<TeamMemberDto>> listMembers(
      @PathVariable("id") String teamId,
      @RequestParam(name = "type", required = false) String type,
      @RequestParam(name = "status", required = false) String status) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        orgService.listMembers(teamId, principal.userId(), isSuperAdmin(principal), type, status));
  }

  /**
   * 查询团队成员详情（TM-027）。
   *
   * @param teamId 团队 ID
   * @param memberId 成员 ID
   * @return 成员详情
   */
  @GetMapping("/{id}/members/{memberId}")
  public ApiResponse<TeamMemberDto> getMember(
      @PathVariable("id") String teamId, @PathVariable("memberId") String memberId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        orgService.getMemberDetail(teamId, memberId, principal.userId(), isSuperAdmin(principal)));
  }

  /**
   * 批量添加团队成员（TM-020 / TM-021）。
   *
   * @param teamId 团队 ID
   * @param request 批量添加成员请求体
   * @return 新增成员列表
   */
  @PostMapping("/{id}/members")
  public ApiResponse<List<TeamMemberDto>> addMembers(
      @PathVariable("id") String teamId, @Valid @RequestBody AddTeamMembersRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    List<AddTeamMemberItem> items =
        request.members().stream()
            .map(
                m ->
                    new AddTeamMemberItem(
                        m.type(),
                        m.userId(),
                        m.agentDefinitionId(),
                        m.displayName(),
                        m.teamRole(),
                        m.responsibility()))
            .toList();
    return ApiResponse.ok(
        orgService.addMembers(teamId, principal.userId(), isSuperAdmin(principal), items));
  }

  /**
   * 更新成员显示名、角色与职责说明（TM-023 / TM-024）。
   *
   * @param teamId 团队 ID
   * @param memberId 成员 ID
   * @param request 更新请求体
   * @return 更新后的成员详情
   */
  @PatchMapping("/{id}/members/{memberId}")
  public ApiResponse<TeamMemberDto> updateMember(
      @PathVariable("id") String teamId,
      @PathVariable("memberId") String memberId,
      @Valid @RequestBody UpdateTeamMemberRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    UpdateTeamMemberCommand command =
        new UpdateTeamMemberCommand(
            request.displayName(),
            request.teamRole(),
            request.responsibility(),
            request.expectedVersion());
    return ApiResponse.ok(
        orgService.updateMember(
            teamId, memberId, principal.userId(), isSuperAdmin(principal), command));
  }

  /**
   * 设置团队 Leader（TM-025）。
   *
   * @param teamId 团队 ID
   * @param memberId 成员 ID
   * @return 更新后的 Leader 成员详情
   */
  @PostMapping("/{id}/members/{memberId}:setLeader")
  public ApiResponse<TeamMemberDto> setLeader(
      @PathVariable("id") String teamId, @PathVariable("memberId") String memberId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        orgService.setLeader(teamId, memberId, principal.userId(), isSuperAdmin(principal)));
  }

  /**
   * 取消团队 Leader（TM-025）。
   *
   * @param teamId 团队 ID
   * @return 空成功响应
   */
  @PostMapping("/{id}:clearLeader")
  public ApiResponse<Void> clearLeader(@PathVariable("id") String teamId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    orgService.clearLeader(teamId, principal.userId(), isSuperAdmin(principal));
    return ApiResponse.ok();
  }

  /**
   * 暂停 Agent 成员并发布暂停事件。
   *
   * @param teamId 团队 ID
   * @param memberId 成员 ID
   * @param request 可选原因请求体
   * @return 暂停后的成员详情
   */
  @PostMapping("/{id}/members/{memberId}:pause")
  public ApiResponse<TeamMemberDto> pauseMember(
      @PathVariable("id") String teamId,
      @PathVariable("memberId") String memberId,
      @Valid @RequestBody(required = false) PauseMemberRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    String reason = request == null ? null : request.reason();
    return ApiResponse.ok(
        orgService.pauseMember(
            teamId, memberId, principal.userId(), isSuperAdmin(principal), reason));
  }

  /**
   * 恢复已暂停的 Agent 成员。
   *
   * @param teamId 团队 ID
   * @param memberId 成员 ID
   * @param request 可选原因请求体
   * @return 恢复后的成员详情
   */
  @PostMapping("/{id}/members/{memberId}:resume")
  public ApiResponse<TeamMemberDto> resumeMember(
      @PathVariable("id") String teamId,
      @PathVariable("memberId") String memberId,
      @Valid @RequestBody(required = false) PauseMemberRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    String reason = request == null ? null : request.reason();
    return ApiResponse.ok(
        orgService.resumeMember(
            teamId, memberId, principal.userId(), isSuperAdmin(principal), reason));
  }

  /**
   * 移除团队成员（TM-022）。
   *
   * @param teamId 团队 ID
   * @param memberId 成员 ID
   * @return 移除结果（含待转交提示）
   */
  @DeleteMapping("/{id}/members/{memberId}")
  public ApiResponse<RemoveTeamMemberResultDto> removeMember(
      @PathVariable("id") String teamId, @PathVariable("memberId") String memberId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        orgService.removeMember(teamId, memberId, principal.userId(), isSuperAdmin(principal)));
  }

  private static boolean isSuperAdmin(TeamsPrincipal principal) {
    return principal.hasRole(TeamsPrincipal.ROLE_SUPER_ADMIN);
  }
}

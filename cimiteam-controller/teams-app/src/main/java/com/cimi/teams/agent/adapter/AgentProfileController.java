package com.cimi.teams.agent.adapter;

import com.cimi.teams.agent.api.AgentProfileDto;
import com.cimi.teams.agent.api.AgentProviderDto;
import com.cimi.teams.agent.api.AgentVersionDto;
import com.cimi.teams.agent.api.SessionPermissionRuleDto;
import com.cimi.teams.agent.application.AgentApplicationService;
import com.cimi.teams.agent.application.CreateAgentProfileCommand;
import com.cimi.teams.agent.application.CreateAgentVersionCommand;
import com.cimi.teams.agent.application.UpdateAgentProfileCommand;
import com.cimi.teams.agent.domain.AgentProfileStatus;
import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.project.api.ProjectFacade;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Agent 定义目录、执行提供方与工具权限策略 REST 控制器（{@code phase1-api.md §5}，AG-060 ~ 062、AG-066、AD-006）。
 *
 * <p>仅在进程启用 {@link TeamsRole#API} 角色时装配。兼容 {@code /api/v1/agents} 与 {@code
 * /api/v1/agent-definitions} 路径。
 */
@RestController
@RequestMapping("/api/v1")
@ConditionalOnTeamsRole(TeamsRole.API)
public class AgentProfileController {

  private static final Set<String> AGENT_ADMIN_ROLES =
      Set.of(TeamsPrincipal.ROLE_SUPER_ADMIN, "PLATFORM_ADMIN", "ADMIN");

  private final AgentApplicationService agentService;
  private final CurrentUserResolver currentUserResolver;
  private final ProjectFacade projects;

  /**
   * 构造 Agent 管理控制器。
   *
   * @param agentService Agent 应用服务
   * @param currentUserResolver 当前登录主体解析器
   */
  public AgentProfileController(
      AgentApplicationService agentService,
      CurrentUserResolver currentUserResolver,
      ProjectFacade projects) {
    this.agentService = agentService;
    this.currentUserResolver = currentUserResolver;
    this.projects = projects;
  }

  // ==================== 执行提供方 (AG-062) ====================

  /**
   * 查询执行提供方列表与能力声明（AG-062）。
   *
   * @return 执行提供方列表
   */
  @GetMapping("/agent-providers")
  public ApiResponse<List<AgentProviderDto>> listProviders() {
    currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(agentService.listProviders());
  }

  /**
   * 修改执行提供方状态与配置（AG-062，仅管理员）。
   *
   * @param code 提供方编码
   * @param request 更新请求体
   * @return 更新后的执行提供方 DTO
   */
  @PatchMapping("/agent-providers/{code}")
  public ApiResponse<AgentProviderDto> updateProvider(
      @PathVariable("code") String code, @RequestBody UpdateAgentProviderRequest request) {
    requireAgentAdmin();
    return ApiResponse.ok(
        agentService.updateProvider(
            code, request.status(), request.configJson(), request.expectedVersion()));
  }

  // ==================== Agent 目录与白名单 (AG-060 / AD-006) ====================

  /**
   * 查询 Agent 定义列表（普通用户仅可见 {@code ACTIVE} 白名单）。
   *
   * @param status 可选状态筛选（仅管理员生效）
   * @param keyword 可选名称/描述关键词
   * @return Agent 定义列表
   */
  @GetMapping({"/agents", "/agent-definitions"})
  public ApiResponse<List<AgentProfileDto>> listProfiles(
      @RequestParam(name = "status", required = false) String status,
      @RequestParam(name = "projectId", required = false) String projectId,
      @RequestParam(name = "keyword", required = false) String keyword) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    if (projectId != null) {
      if (!projects.isProjectMember(projectId, principal.userId())) {
        throw new BizException(CommonErrorCode.COMMON_4030);
      }
      return ApiResponse.ok(
          agentService.listProfiles(
              status, keyword, isAgentAdmin(principal), projectId, principal.userId()));
    }
    return ApiResponse.ok(agentService.listProfiles(status, keyword, isAgentAdmin(principal)));
  }

  /**
   * 查询单个 Agent 定义详情（含当前版本配置）。
   *
   * @param id Agent 定义 ID
   * @return Agent 详情 DTO
   */
  @GetMapping({"/agents/{id}", "/agent-definitions/{id}"})
  public ApiResponse<AgentProfileDto> getProfile(@PathVariable("id") String id) {
    TeamsPrincipal principal = requireProfileAccess(id, false);
    return ApiResponse.ok(agentService.getProfile(id, isAgentAdmin(principal)));
  }

  /**
   * 新建 Agent 定义（同时生成版本 1，仅管理员）。
   *
   * @param request 新建请求体
   * @return 新建后的 Agent 详情 DTO
   */
  @PostMapping({"/agents", "/agent-definitions"})
  public ApiResponse<AgentProfileDto> createProfile(
      @Valid @RequestBody CreateAgentProfileRequest request) {
    TeamsPrincipal principal = requireAgentAdmin();
    CreateAgentProfileCommand command =
        new CreateAgentProfileCommand(
            request.name(),
            request.description(),
            request.avatarUrl(),
            request.providerCode(),
            request.model(),
            request.instructions(),
            request.toolPolicyJson(),
            request.extraMcpServersJson(),
            request.limitsJson(),
            request.autoPostOutput());
    if (request.projectId() != null
        || request.clientKey() != null
        || Boolean.TRUE.equals(request.personal())) {
      if (request.clientKey() == null
          || request.projectId() == null
          || request.projectId().isBlank()) {
        throw new BizException(CommonErrorCode.COMMON_4000, "工作空间 Bot 需要 projectId 和 clientKey");
      }
      var scope =
          new AgentProfileDto.Scope(
              request.projectId(),
              request.clientKey(),
              Boolean.TRUE.equals(request.personal()) ? principal.userId() : null);
      checkScope(scope, principal.userId(), true);
      return ApiResponse.ok(agentService.createProfile(command, scope));
    }
    return ApiResponse.ok(agentService.createProfile(command));
  }

  /**
   * 修改 Agent 定义名称、描述或头像（仅管理员）。
   *
   * @param id Agent 定义 ID
   * @param request 更新请求体
   * @return 更新后的 Agent 详情 DTO
   */
  @PatchMapping({"/agents/{id}", "/agent-definitions/{id}"})
  public ApiResponse<AgentProfileDto> updateProfile(
      @PathVariable("id") String id, @Valid @RequestBody UpdateAgentProfileRequest request) {
    requireProfileAccess(id, true);
    UpdateAgentProfileCommand command =
        new UpdateAgentProfileCommand(
            request.name(), request.description(), request.avatarUrl(), request.expectedVersion());
    return ApiResponse.ok(agentService.updateProfileMetadata(id, command));
  }

  // ==================== 工具权限策略查询与更新 ====================

  /**
   * 查询指定 Agent 当前生效的工具权限策略 JSON。
   *
   * @param id Agent 定义 ID
   * @return 工具权限策略载体
   */
  @GetMapping({"/agents/{id}/policy", "/agent-definitions/{id}/policy"})
  public ApiResponse<Map<String, String>> getToolPolicy(@PathVariable("id") String id) {
    requireProfileAccess(id, false);
    String policyJson = agentService.getToolPolicyJson(id);
    return ApiResponse.ok(Map.of("agentId", id, "toolPolicyJson", policyJson));
  }

  /**
   * 更新指定 Agent 的工具权限策略（自动生成不可变新版本，仅管理员）。
   *
   * @param id Agent 定义 ID
   * @param request 策略更新请求体
   * @return 更新后的 Agent 详情 DTO
   */
  @PatchMapping({"/agents/{id}/policy", "/agent-definitions/{id}/policy"})
  public ApiResponse<AgentProfileDto> updateToolPolicy(
      @PathVariable("id") String id, @Valid @RequestBody UpdateAgentPolicyRequest request) {
    requireProfileAccess(id, true);
    return ApiResponse.ok(
        agentService.updateToolPolicy(
            id, request.toolPolicyJson(), request.changeNote(), request.expectedVersion()));
  }

  // ==================== 版本管理与启停复制 (AG-060 / AG-061) ====================

  /**
   * 发布 Agent 新配置版本（AG-061，仅管理员）。
   *
   * @param id Agent 定义 ID
   * @param request 新版本请求体
   * @return 更新后的 Agent 详情 DTO
   */
  @PostMapping({"/agents/{id}/versions", "/agent-definitions/{id}/versions"})
  public ApiResponse<AgentProfileDto> createVersion(
      @PathVariable("id") String id, @Valid @RequestBody CreateAgentVersionRequest request) {
    requireProfileAccess(id, true);
    CreateAgentVersionCommand command =
        new CreateAgentVersionCommand(
            request.model(),
            request.instructions(),
            request.toolPolicyJson(),
            request.extraMcpServersJson(),
            request.limitsJson(),
            request.autoPostOutput(),
            request.changeNote(),
            request.expectedVersion());
    return ApiResponse.ok(agentService.createNewVersion(id, command));
  }

  /**
   * 查询 Agent 历史版本列表（AG-061，仅管理员）。
   *
   * @param id Agent 定义 ID
   * @return 历史版本列表
   */
  @GetMapping({"/agents/{id}/versions", "/agent-definitions/{id}/versions"})
  public ApiResponse<List<AgentVersionDto>> listVersions(@PathVariable("id") String id) {
    requireProfileAccess(id, true);
    return ApiResponse.ok(agentService.listVersions(id));
  }

  /**
   * 复制 Agent 定义为新定义（AG-060，仅管理员）。
   *
   * @param id 源 Agent 定义 ID
   * @param newName 新名称（可选）
   * @return 新建后的 Agent 详情 DTO
   */
  @PostMapping({"/agents/{id}:copy", "/agent-definitions/{id}:copy"})
  public ApiResponse<AgentProfileDto> copyProfile(
      @PathVariable("id") String id,
      @RequestParam(name = "name", required = false) String newName) {
    requireProfileAccess(id, true);
    if (agentService.scope(id) != null)
      throw new BizException(CommonErrorCode.COMMON_4030, "请在原工作空间内复制 Agent");
    return ApiResponse.ok(agentService.copyProfile(id, newName));
  }

  /**
   * 停用 Agent 定义（AG-060，仅管理员）。
   *
   * @param id Agent 定义 ID
   * @return 更新后的 Agent 详情 DTO
   */
  @PostMapping({"/agents/{id}:disable", "/agent-definitions/{id}:disable"})
  public ApiResponse<AgentProfileDto> disableProfile(@PathVariable("id") String id) {
    requireProfileAccess(id, true);
    return ApiResponse.ok(agentService.setProfileStatus(id, AgentProfileStatus.DISABLED));
  }

  /**
   * 启用 Agent 定义（AG-060，仅管理员）。
   *
   * @param id Agent 定义 ID
   * @return 更新后的 Agent 详情 DTO
   */
  @PostMapping({"/agents/{id}:enable", "/agent-definitions/{id}:enable"})
  public ApiResponse<AgentProfileDto> enableProfile(@PathVariable("id") String id) {
    requireProfileAccess(id, true);
    return ApiResponse.ok(agentService.setProfileStatus(id, AgentProfileStatus.ACTIVE));
  }

  // ==================== 会话级权限规则查看与撤销 (AG-066) ====================

  /**
   * 查询指定成员会话下有效的记住权限规则（AG-066）。
   *
   * @param memberSessionId 成员会话 ID
   * @return 有效会话级权限规则列表
   */
  @GetMapping("/member-sessions/{memberSessionId}/permission-rules")
  public ApiResponse<List<SessionPermissionRuleDto>> listSessionRules(
      @PathVariable("memberSessionId") String memberSessionId) {
    currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(agentService.listSessionRules(memberSessionId));
  }

  /**
   * 撤销指定的会话级权限规则（AG-066）。
   *
   * @param ruleId 规则 ID
   * @return 撤销后的规则 DTO
   */
  @PostMapping("/session-permission-rules/{ruleId}:revoke")
  public ApiResponse<SessionPermissionRuleDto> revokeSessionRule(
      @PathVariable("ruleId") String ruleId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(agentService.revokeSessionRule(ruleId, principal.userId()));
  }

  private TeamsPrincipal requireProfileAccess(String id, boolean write) {
    TeamsPrincipal principal =
        write ? requireAgentAdmin() : currentUserResolver.requireCurrentUser();
    AgentProfileDto.Scope scope = agentService.scope(id);
    if (scope != null) checkScope(scope, principal.userId(), write);
    return principal;
  }

  private void checkScope(AgentProfileDto.Scope scope, String user, boolean write) {
    String project = scope.projectId();
    if (!scope.visibleTo(project, user)
        || !projects.isProjectMember(project, user)
        || (write
            && scope.privateUserId() == null
            && !projects.hasProjectAdminRole(project, user))) {
      throw new BizException(CommonErrorCode.COMMON_4030);
    }
    if (write) projects.requireActiveProject(project);
  }

  private TeamsPrincipal requireAgentAdmin() {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    if (!isAgentAdmin(principal)) {
      throw new BizException(CommonErrorCode.COMMON_4030, "仅平台管理员可管理 Agent 定义与策略");
    }
    return principal;
  }

  private static boolean isAgentAdmin(TeamsPrincipal principal) {
    for (String role : AGENT_ADMIN_ROLES) {
      if (principal.hasRole(role)) {
        return true;
      }
    }
    return false;
  }
}

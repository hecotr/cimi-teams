package com.cimi.teams.query.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.query.api.PersonalWorkbenchDto;
import com.cimi.teams.query.api.TeamWorkbenchDto;
import com.cimi.teams.query.api.WorkbenchQueryFacade;
import java.util.List;
import java.util.Objects;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 跨模块只读工作台聚合 REST 控制器（PW-001 ~ PW-008 / TW-001 ~ TW-004）。
 *
 * <p>仅在进程启用 {@link TeamsRole#API} 角色时装配。提供个人工作台首页与团队主页/任务看板聚合查询接口。
 */
@RestController
@RequestMapping("/api/v1")
@ConditionalOnTeamsRole(TeamsRole.API)
public class WorkbenchQueryController {

  private final WorkbenchQueryFacade workbenchQueryFacade;
  private final CurrentUserResolver currentUserResolver;

  /**
   * 构造工作台聚合控制器。
   *
   * @param workbenchQueryFacade 工作台聚合门面服务
   * @param currentUserResolver 当前登录主体解析器
   */
  public WorkbenchQueryController(
      WorkbenchQueryFacade workbenchQueryFacade, CurrentUserResolver currentUserResolver) {
    this.workbenchQueryFacade = Objects.requireNonNull(workbenchQueryFacade);
    this.currentUserResolver = Objects.requireNonNull(currentUserResolver);
  }

  /**
   * 查询个人工作台首页聚合数据（待办数、未读通知数、我的项目/团队摘要，PW-001）。
   *
   * @param projectIds 可选项目 ID 列表
   * @param teamIds 可选团队 ID 列表
   * @return 个人工作台聚合响应
   */
  @GetMapping("/me/workbench")
  public ApiResponse<PersonalWorkbenchDto> getMyWorkbench(
      @RequestParam(name = "projectIds", required = false) List<String> projectIds,
      @RequestParam(name = "teamIds", required = false) List<String> teamIds) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        workbenchQueryFacade.getPersonalWorkbench(principal.userId(), projectIds, teamIds));
  }

  /**
   * 查询团队主页与任务看板聚合数据（团队概览、成员状态面板、按状态分组的任务看板，TW-001 ~ TW-004）。
   *
   * @param teamId 团队 ID
   * @return 团队工作台聚合响应
   */
  @GetMapping("/teams/{teamId}/workbench")
  public ApiResponse<TeamWorkbenchDto> getTeamWorkbench(@PathVariable("teamId") String teamId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    boolean isSuperAdmin = principal.hasRole(TeamsPrincipal.ROLE_SUPER_ADMIN);
    return ApiResponse.ok(
        workbenchQueryFacade.getTeamWorkbench(principal.userId(), teamId, isSuperAdmin));
  }
}

package com.cimi.teams.definition.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.definition.api.CollabDefinitionDto;
import com.cimi.teams.definition.api.DefinitionFacade;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 协作定义只读查询 REST 控制器（CD-005、CD-008）。
 *
 * <p>一期不开放协作定义编辑，仅提供内置默认协作定义及团队生效协作定义的只读查询接口。仅在进程启用 {@link TeamsRole#API} 角色时装配。
 */
@RestController
@RequestMapping("/api/v1")
@ConditionalOnTeamsRole(TeamsRole.API)
public class CollabDefinitionController {

  private final DefinitionFacade definitionFacade;
  private final CurrentUserResolver currentUserResolver;

  /**
   * 构造协作定义只读查询控制器。
   *
   * @param definitionFacade 协作定义门面服务
   * @param currentUserResolver 当前登录主体解析器
   */
  public CollabDefinitionController(
      DefinitionFacade definitionFacade, CurrentUserResolver currentUserResolver) {
    this.definitionFacade = definitionFacade;
    this.currentUserResolver = currentUserResolver;
  }

  /**
   * 查询一期内置默认协作定义与防循环 Guard 参数。
   *
   * @return 内置默认协作定义
   */
  @GetMapping("/collab-definitions/default")
  public ApiResponse<CollabDefinitionDto> getDefaultCollabDefinition() {
    currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(definitionFacade.getBuiltinDefaultDefinition());
  }

  /**
   * 查询指定团队当前生效的协作定义与防循环 Guard 参数。
   *
   * @param teamId 团队 ID
   * @return 团队生效的协作定义
   */
  @GetMapping("/teams/{teamId}/collab-definition")
  public ApiResponse<CollabDefinitionDto> getTeamCollabDefinition(
      @PathVariable("teamId") String teamId) {
    currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(definitionFacade.getEffectiveDefinitionForTeam(teamId));
  }
}

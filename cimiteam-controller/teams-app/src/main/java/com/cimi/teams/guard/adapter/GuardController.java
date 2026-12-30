package com.cimi.teams.guard.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.guard.api.GuardEventDto;
import com.cimi.teams.guard.api.GuardFacade;
import com.cimi.teams.guard.domain.GuardEvaluationRules;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import java.util.List;
import java.util.Objects;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 防护拦截事件查询 REST 控制器（AG-044 / OPS-008）。
 *
 * <p>仅在进程启用 {@link TeamsRole#API} 角色时装配。
 */
@RestController
@RequestMapping("/api/v1")
@ConditionalOnTeamsRole(TeamsRole.API)
public class GuardController {

  private final GuardFacade guardFacade;
  private final CurrentUserResolver currentUserResolver;
  private final OrgFacade org;

  /**
   * 构造防护事件查询控制器。
   *
   * @param guardFacade 防护门面服务
   * @param currentUserResolver 当前登录主体解析器
   */
  public GuardController(
      GuardFacade guardFacade, CurrentUserResolver currentUserResolver, OrgFacade org) {
    this.org = Objects.requireNonNull(org);
    this.guardFacade = Objects.requireNonNull(guardFacade, "guardFacade must not be null");
    this.currentUserResolver =
        Objects.requireNonNull(currentUserResolver, "currentUserResolver must not be null");
  }

  /**
   * 按时间倒序查询指定团队的防护拦截记录列表。
   *
   * @param teamId 团队 ID
   * @param limit 返回条数上限（默认 50，最大 200）
   * @return 统一响应信封包裹的防护事件列表
   */
  @GetMapping("/teams/{teamId}/guard-events")
  public ApiResponse<List<GuardEventDto>> listTeamGuardEvents(
      @PathVariable("teamId") String teamId,
      @RequestParam(name = "limit", required = false, defaultValue = "50") Integer limit) {
    if (!org.isTeamMember(teamId, currentUserResolver.requireCurrentUser().userId())) {
      throw new BizException(CommonErrorCode.COMMON_4030);
    }
    int effectiveLimit = limit == null ? GuardEvaluationRules.DEFAULT_LIMIT : limit;
    return ApiResponse.ok(guardFacade.listGuardEvents(teamId, effectiveLimit));
  }
}

package com.cimi.teams.router.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.im.api.ImFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.router.api.RouteDecisionDto;
import com.cimi.teams.router.api.RouterFacade;
import com.cimi.teams.router.domain.DeterministicRoutingEngine;
import java.util.List;
import java.util.Objects;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 会话路由决策历史查询 REST 控制器（AG-001 / OPS-007）。
 *
 * <p>仅在进程启用 {@link TeamsRole#API} 角色时装配。
 */
@RestController
@RequestMapping("/api/v1")
@ConditionalOnTeamsRole(TeamsRole.API)
public class RouterController {

  private final RouterFacade routerFacade;
  private final ImFacade im;
  private final CurrentUserResolver currentUserResolver;

  /**
   * 构造路由决策查询控制器。
   *
   * @param routerFacade 路由门面服务
   * @param im 会话可见性校验
   * @param currentUserResolver 当前登录主体解析器
   */
  public RouterController(
      RouterFacade routerFacade, CurrentUserResolver currentUserResolver, ImFacade im) {
    this.im = Objects.requireNonNull(im, "im must not be null");
    this.routerFacade = Objects.requireNonNull(routerFacade, "routerFacade must not be null");
    this.currentUserResolver =
        Objects.requireNonNull(currentUserResolver, "currentUserResolver must not be null");
  }

  /**
   * 按时间倒序查询指定 IM 会话的路由决策历史。
   *
   * @param conversationId 会话 ID
   * @param limit 返回条数上限（默认 50，最大 200）
   * @return 统一响应信封包裹的路由决策列表
   */
  @GetMapping("/conversations/{conversationId}/route-decisions")
  public ApiResponse<List<RouteDecisionDto>> listConversationRouteDecisions(
      @PathVariable("conversationId") String conversationId,
      @RequestParam(name = "limit", required = false, defaultValue = "50") Integer limit) {
    var user = currentUserResolver.requireCurrentUser();
    if (im.visibleConversation(conversationId, user.userId()).isEmpty()) {
      throw new BizException(CommonErrorCode.COMMON_4030, "没有该会话的访问权限");
    }
    int effectiveLimit = limit == null ? DeterministicRoutingEngine.DEFAULT_LIMIT : limit;
    return ApiResponse.ok(routerFacade.listRouteDecisions(conversationId, effectiveLimit));
  }
}

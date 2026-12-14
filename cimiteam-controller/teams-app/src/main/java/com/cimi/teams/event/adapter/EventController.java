package com.cimi.teams.event.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.event.api.EventRecordDto;
import com.cimi.teams.event.api.EventStoreFacade;
import com.cimi.teams.event.domain.EventStorePolicy;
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
 * 领域事件流 REST 控制器（EV-002）。
 *
 * <p>仅在进程启用 {@link TeamsRole#API} 角色时装配，支持按团队与事件类型查询事件流。
 */
@RestController
@RequestMapping("/api/v1/teams")
@ConditionalOnTeamsRole(TeamsRole.API)
public class EventController {

  private final com.cimi.teams.org.api.OrgFacade org;
  private final EventStoreFacade eventStoreFacade;
  private final CurrentUserResolver currentUserResolver;

  /**
   * 构造领域事件流控制器。
   *
   * @param eventStoreFacade 领域事件存储门面
   * @param currentUserResolver 当前登录主体解析器
   */
  public EventController(
      EventStoreFacade eventStoreFacade,
      CurrentUserResolver currentUserResolver,
      com.cimi.teams.org.api.OrgFacade org) {
    this.org = org;
    this.eventStoreFacade = Objects.requireNonNull(eventStoreFacade);
    this.currentUserResolver = Objects.requireNonNull(currentUserResolver);
  }

  /**
   * 查询指定团队的领域事件流（按创建时间倒序）。
   *
   * @param teamId 团队 ID
   * @param eventType 可选事件类型过滤条件
   * @param limit 可选返回条数上限（默认 50，最大 200）
   * @return 领域事件列表响应
   */
  @GetMapping("/{teamId}/events")
  public ApiResponse<List<EventRecordDto>> listTeamEvents(
      @PathVariable("teamId") String teamId,
      @RequestParam(name = "eventType", required = false) String eventType,
      @RequestParam(name = "limit", required = false) Integer limit) {
    var user = currentUserResolver.requireCurrentUser();
    if (!org.isTeamMember(teamId, user.userId()))
      throw new com.cimi.teams.platform.core.error.BizException(
          com.cimi.teams.platform.core.error.CommonErrorCode.COMMON_4030);
    int effectiveLimit = limit == null ? EventStorePolicy.DEFAULT_LIMIT : limit;
    return ApiResponse.ok(eventStoreFacade.listEvents(teamId, eventType, effectiveLimit));
  }

  @GetMapping("/events/catalog")
  public ApiResponse<List<String>> catalog() {
    currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(List.of("task.activity", "file.changed"));
  }
}

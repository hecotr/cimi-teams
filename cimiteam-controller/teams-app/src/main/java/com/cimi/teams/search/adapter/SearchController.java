package com.cimi.teams.search.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.search.api.MessageSearchResultDto;
import com.cimi.teams.search.api.SearchFacade;
import com.cimi.teams.search.api.TaskSearchResultDto;
import java.time.LocalDateTime;
import java.util.Objects;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 搜索 REST 控制器（SR-002 ~ SR-004）。
 *
 * <p>仅在进程启用 {@link TeamsRole#API} 角色时装配。提供会话内消息搜索与团队任务搜索接口。
 */
@RestController
@RequestMapping("/api/v1")
@ConditionalOnTeamsRole(TeamsRole.API)
public class SearchController {

  private final SearchFacade searchFacade;
  private final CurrentUserResolver currentUserResolver;

  /**
   * 构造搜索控制器。
   *
   * @param searchFacade 搜索门面服务
   * @param currentUserResolver 当前登录主体解析器
   */
  public SearchController(SearchFacade searchFacade, CurrentUserResolver currentUserResolver) {
    this.searchFacade = Objects.requireNonNull(searchFacade);
    this.currentUserResolver = Objects.requireNonNull(currentUserResolver);
  }

  /**
   * 会话内消息搜索（按关键词、发送者、时间范围过滤，返回 {@code seq} 供跳转定位，SR-002 / SR-004）。
   *
   * @param conversationId 会话 ID
   * @param q 可选关键词
   * @param senderMemberId 可选发送者成员 ID
   * @param fromTime 可选起始时间（ISO-8601 本地时间）
   * @param toTime 可选结束时间（ISO-8601 本地时间）
   * @param afterSeq 可选扫描起始序号
   * @param limit 可选返回条数上限
   * @return 消息搜索结果
   */
  @GetMapping("/conversations/{conversationId}/messages:search")
  public ApiResponse<MessageSearchResultDto> searchConversationMessages(
      @PathVariable("conversationId") String conversationId,
      @RequestParam(name = "q", required = false) String q,
      @RequestParam(name = "senderMemberId", required = false) String senderMemberId,
      @RequestParam(name = "fromTime", required = false)
          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          LocalDateTime fromTime,
      @RequestParam(name = "toTime", required = false)
          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          LocalDateTime toTime,
      @RequestParam(name = "afterSeq", required = false) Long afterSeq,
      @RequestParam(name = "limit", required = false) Integer limit) {
    var user = humanUser();
    return ApiResponse.ok(
        searchFacade.searchConversationMessages(
            user, conversationId, q, senderMemberId, fromTime, toTime, afterSeq, limit));
  }

  /**
   * 团队任务搜索（按标题/描述关键词、状态、优先级、执行者过滤，SR-003）。
   *
   * @param teamId 团队 ID
   * @param q 可选关键词
   * @param status 可选任务状态
   * @param priority 可选任务优先级
   * @param assigneeMemberId 可选执行者成员 ID
   * @param limit 可选返回条数上限
   * @return 任务搜索结果
   */
  @GetMapping("/teams/{teamId}/tasks:search")
  public ApiResponse<TaskSearchResultDto> searchTeamTasks(
      @PathVariable("teamId") String teamId,
      @RequestParam(name = "q", required = false) String q,
      @RequestParam(name = "status", required = false) String status,
      @RequestParam(name = "priority", required = false) String priority,
      @RequestParam(name = "assigneeMemberId", required = false) String assigneeMemberId,
      @RequestParam(name = "limit", required = false) Integer limit) {
    var user = humanUser();
    return ApiResponse.ok(
        searchFacade.searchTeamTasks(user, teamId, q, status, priority, assigneeMemberId, limit));
  }

  private String humanUser() {
    var principal = currentUserResolver.requireCurrentUser();
    if (!principal.isHuman())
      throw new com.cimi.teams.platform.core.error.BizException(
          com.cimi.teams.platform.core.error.CommonErrorCode.COMMON_4030, "仅限真人搜索");
    return principal.userId();
  }
}

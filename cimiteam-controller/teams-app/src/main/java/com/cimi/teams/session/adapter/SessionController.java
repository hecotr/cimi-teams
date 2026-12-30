package com.cimi.teams.session.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.session.api.MemberSessionDto;
import com.cimi.teams.session.api.SessionFacade;
import com.cimi.teams.session.api.TeamSessionDto;
import java.util.List;
import java.util.Objects;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 协作会话与成员会话只读查询 REST 控制器。
 *
 * <p>仅在进程启用 {@link TeamsRole#API} 角色时装配，对外提供团队协作会话列表与成员会话详情只读查询接口。
 */
@RestController
@RequestMapping("/api/v1")
@ConditionalOnTeamsRole(TeamsRole.API)
public class SessionController {

  private final SessionFacade sessionFacade;
  private final CurrentUserResolver currentUserResolver;
  private final OrgFacade org;

  /**
   * 构造会话只读查询控制器。
   *
   * @param sessionFacade 会话模块门面服务
   * @param currentUserResolver 当前登录主体解析器
   */
  public SessionController(
      SessionFacade sessionFacade, CurrentUserResolver currentUserResolver, OrgFacade org) {
    this.org = Objects.requireNonNull(org);
    this.sessionFacade = Objects.requireNonNull(sessionFacade, "sessionFacade must not be null");
    this.currentUserResolver =
        Objects.requireNonNull(currentUserResolver, "currentUserResolver must not be null");
  }

  /**
   * 查询指定团队下的协作会话列表。
   *
   * @param teamId 团队 ID
   * @return 团队协作会话列表
   */
  @GetMapping("/teams/{teamId}/sessions")
  public ApiResponse<List<TeamSessionDto>> listTeamSessions(@PathVariable("teamId") String teamId) {
    if (!org.isTeamMember(teamId, currentUserResolver.requireCurrentUser().userId())) {
      throw new BizException(CommonErrorCode.COMMON_4030);
    }
    return ApiResponse.ok(sessionFacade.listTeamSessions(teamId));
  }

  /**
   * 查询指定成员会话详情。
   *
   * @param id 成员会话 ID
   * @return 成员会话详情
   */
  @GetMapping("/member-sessions/{id}")
  public ApiResponse<MemberSessionDto> getMemberSession(@PathVariable("id") String id) {
    String actor = currentUserResolver.requireCurrentUser().userId();
    MemberSessionDto dto =
        sessionFacade
            .findMemberSessionById(id)
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040, "成员会话不存在"));
    if (sessionFacade
        .findTeamSessionById(dto.teamSessionId())
        .filter(session -> org.isTeamMember(session.teamId(), actor))
        .isEmpty()) {
      throw new BizException(CommonErrorCode.COMMON_4030);
    }
    return ApiResponse.ok(dto);
  }
}

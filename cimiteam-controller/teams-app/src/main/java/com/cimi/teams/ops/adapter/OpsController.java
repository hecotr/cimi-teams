package com.cimi.teams.ops.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.ops.api.DeadLetterDto;
import com.cimi.teams.ops.api.OpsFacade;
import com.cimi.teams.ops.api.OpsHealthSummaryDto;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import java.util.List;
import java.util.Objects;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 运维与可观测 REST 控制器（OPS-005 / OPS-006 / OPS-011 / OPS-012）。
 *
 * <p>仅在进程启用 {@link TeamsRole#API} 角色时装配。提供死信列表查询、死信标记解决与运维健康摘要接口。
 */
@RestController
@RequestMapping("/api/v1/ops")
@ConditionalOnTeamsRole(TeamsRole.API)
public class OpsController {

  private final OpsFacade opsFacade;
  private final CurrentUserResolver currentUserResolver;

  /**
   * 构造运维控制器。
   *
   * @param opsFacade 运维门面服务
   * @param currentUserResolver 当前登录主体解析器
   */
  public OpsController(OpsFacade opsFacade, CurrentUserResolver currentUserResolver) {
    this.opsFacade = Objects.requireNonNull(opsFacade);
    this.currentUserResolver = Objects.requireNonNull(currentUserResolver);
  }

  /**
   * 查询死信记录列表（支持按状态、Topic、条数上限筛选，OPS-005 / OPS-006）。
   *
   * @param status 可选状态筛选
   * @param topic 可选 Topic 筛选
   * @param limit 可选条数上限
   * @return 死信记录列表
   */
  @GetMapping("/dead-letters")
  public ApiResponse<List<DeadLetterDto>> listDeadLetters(
      @RequestParam(name = "status", required = false) String status,
      @RequestParam(name = "topic", required = false) String topic,
      @RequestParam(name = "limit", required = false) Integer limit) {
    requireOperator();
    return ApiResponse.ok(opsFacade.listDeadLetters(status, topic, limit));
  }

  /**
   * 将指定死信记录标记为已解决（默认 {@code RESOLVED}，OPS-005）。
   *
   * @param id 死信主键 ID
   * @param request 可选解决终态请求体
   * @return 更新后的死信记录
   */
  @PostMapping("/dead-letters/{id}:resolve")
  public ApiResponse<DeadLetterDto> resolveDeadLetter(
      @PathVariable("id") String id,
      @RequestBody(required = false) ResolveDeadLetterRequest request) {
    TeamsPrincipal principal = requireOperator();
    String resolutionStatus = request != null ? request.resolutionStatus() : null;
    return ApiResponse.ok(
        opsFacade.markDeadLetterResolved(id, resolutionStatus, principal.userId()));
  }

  /**
   * 获取运维健康状态与死信积压摘要（OPS-011 / OPS-012）。
   *
   * @return 运维健康摘要
   */
  @GetMapping("/health-summary")
  public ApiResponse<OpsHealthSummaryDto> getHealthSummary() {
    currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(opsFacade.getHealthSummary());
  }

  private TeamsPrincipal requireOperator() {
    var principal = currentUserResolver.requireCurrentUser();
    if (!principal.hasRole(TeamsPrincipal.ROLE_SUPER_ADMIN))
      throw new com.cimi.teams.platform.core.error.BizException(
          com.cimi.teams.platform.core.error.CommonErrorCode.COMMON_4030);
    return principal;
  }
}

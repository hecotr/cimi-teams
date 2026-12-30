package com.cimi.teams.mailbox.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.mailbox.api.ActivationDetailDto;
import com.cimi.teams.mailbox.api.ActivationDto;
import com.cimi.teams.mailbox.api.MailboxFacade;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Agent 执行（Activation）查询与控制 REST 控制器（{@code phase1-api.md §11}）。
 *
 * <p>仅在进程启用 {@link TeamsRole#API} 角色时装配。提供执行详情查询（R23）、流式草稿快照查询（R5）、取消在途执行（R27）与按团队查询执行记录。
 */
@RestController
@RequestMapping("/api/v1")
@ConditionalOnTeamsRole(TeamsRole.API)
public class ActivationController {

  private final OrgFacade org;
  private final MailboxFacade mailboxFacade;
  private final CurrentUserResolver currentUserResolver;

  /**
   * 构造 Activation REST 控制器。
   *
   * @param mailboxFacade Mailbox 门面服务
   * @param currentUserResolver 当前用户解析器
   */
  public ActivationController(
      MailboxFacade mailboxFacade, CurrentUserResolver currentUserResolver, OrgFacade org) {
    this.org = org;
    this.mailboxFacade = mailboxFacade;
    this.currentUserResolver = currentUserResolver;
  }

  /**
   * 查询单次 Activation 执行详情（含状态时间线、工具调用摘要与触发待办，R23）。
   *
   * @param activationId Activation ID
   * @return 执行详情统一响应
   */
  @GetMapping("/activations/{id}")
  public ApiResponse<ActivationDetailDto> getActivationDetail(
      @PathVariable("id") String activationId) {
    var principal = currentUserResolver.requireCurrentUser();
    var detail = mailboxFacade.getActivationDetail(activationId);
    if (!org.isTeamMember(detail.activation().teamId(), principal.userId()))
      throw new BizException(CommonErrorCode.COMMON_4030, "无权查看执行详情");
    return ApiResponse.ok(detail);
  }

  /**
   * 取消进行中的 Activation（R27：同事务取消该会话内 {@code chain_depth > 0} 的 READY 待办，并经 ControlService 取消在途
   * Turn）。
   *
   * @param activationId Activation ID
   * @param request 取消请求体（可为空）
   * @return 取消后的 Activation 摘要
   */
  @PostMapping("/activations/{id}:cancel")
  public ApiResponse<ActivationDto> cancelActivation(
      @PathVariable("id") String activationId,
      @RequestBody(required = false) CancelActivationRequest request) {
    String operatorId = currentUserResolver.requireCurrentUser().userId();
    var activation = mailboxFacade.getActivationDetail(activationId).activation();
    if (!org.isTeamMember(activation.teamId(), operatorId))
      throw new BizException(CommonErrorCode.COMMON_4030, "无权取消此执行");
    String reason = request != null ? request.reason() : null;
    return ApiResponse.ok(mailboxFacade.cancelActivation(activationId, reason, operatorId));
  }

  /**
   * 查询指定团队下的 Activation 执行记录列表（按领取时间倒序）。
   *
   * @param teamId 团队 ID
   * @param status 可选状态筛选
   * @param limit 可选返回上限（默认 50，最大 200）
   * @return Activation 摘要列表
   */
  @GetMapping("/teams/{teamId}/activations")
  public ApiResponse<List<ActivationDto>> listTeamActivations(
      @PathVariable("teamId") String teamId,
      @RequestParam(value = "status", required = false) String status,
      @RequestParam(value = "limit", required = false, defaultValue = "50") int limit) {
    if (!org.isTeamMember(teamId, currentUserResolver.requireCurrentUser().userId()))
      throw new BizException(CommonErrorCode.COMMON_4030, "无权查看团队执行记录");
    return ApiResponse.ok(mailboxFacade.listTeamActivations(teamId, status, limit));
  }
}

package com.cimi.teams.budget.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.budget.api.BudgetFacade;
import com.cimi.teams.budget.api.UsageSummaryDto;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.task.api.TaskFacade;
import java.util.Objects;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 预算与用量汇总 REST 控制器（BG-004 / R7）。
 *
 * <p>仅在进程启用 {@link TeamsRole#API} 角色时装配，提供按团队与按任务维度的消耗汇总查询入口。
 */
@RestController
@RequestMapping("/api/v1")
@ConditionalOnTeamsRole(TeamsRole.API)
public class BudgetController {

  private final BudgetFacade budgetFacade;
  private final CurrentUserResolver currentUserResolver;
  private final OrgFacade org;
  private final TaskFacade tasks;

  /**
   * 构造预算与用量汇总控制器。
   *
   * @param budgetFacade 预算门面
   * @param currentUserResolver 当前登录主体解析器
   * @param org 团队成员校验
   * @param tasks 根任务归属查询
   */
  public BudgetController(
      BudgetFacade budgetFacade,
      CurrentUserResolver currentUserResolver,
      OrgFacade org,
      TaskFacade tasks) {
    this.org = Objects.requireNonNull(org);
    this.tasks = Objects.requireNonNull(tasks);
    this.budgetFacade = Objects.requireNonNull(budgetFacade);
    this.currentUserResolver = Objects.requireNonNull(currentUserResolver);
  }

  /**
   * 按团队维度查询消耗汇总。
   *
   * @param teamId 团队 ID
   * @return 团队消耗汇总响应
   */
  @GetMapping("/teams/{teamId}/usage")
  public ApiResponse<UsageSummaryDto> summarizeTeamUsage(@PathVariable("teamId") String teamId) {
    if (!org.isTeamMember(teamId, currentUserResolver.requireCurrentUser().userId())) {
      throw new BizException(CommonErrorCode.COMMON_4030);
    }
    return ApiResponse.ok(budgetFacade.summarizeTeamUsage(teamId));
  }

  /**
   * 按任务（根任务）维度查询消耗汇总。
   *
   * @param taskId 根任务 ID
   * @return 任务消耗汇总响应
   */
  @GetMapping("/tasks/{taskId}/usage")
  public ApiResponse<UsageSummaryDto> summarizeTaskUsage(@PathVariable("taskId") String taskId) {
    String actor = currentUserResolver.requireCurrentUser().userId();
    if (tasks
        .findTaskById(taskId)
        .filter(t -> taskId.equals(t.rootId()) && org.isTeamMember(t.teamId(), actor))
        .isEmpty()) {
      throw new BizException(CommonErrorCode.COMMON_4030);
    }
    return ApiResponse.ok(budgetFacade.summarizeTaskUsage(taskId));
  }
}

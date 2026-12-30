package com.cimi.teams.task.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.task.application.TaskExecutionPlans;
import com.cimi.teams.task.application.TaskExecutionPlans.Plan;
import com.cimi.teams.task.application.TaskExecutionPlans.Proposal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tasks/{task}/execution-plan")
@ConditionalOnTeamsRole(TeamsRole.API)
public class ExecutionPlanController {
  private final TaskExecutionPlans plans;
  private final CurrentUserResolver current;

  public ExecutionPlanController(TaskExecutionPlans plans, CurrentUserResolver current) {
    this.plans = plans;
    this.current = current;
  }

  @GetMapping
  public ApiResponse<Plan> view(@PathVariable String task) {
    return ApiResponse.ok(plans.view(task, current.requireCurrentUser().userId()));
  }

  @PostMapping
  public ApiResponse<Plan> propose(@PathVariable String task, @RequestBody Proposal proposal) {
    return ApiResponse.ok(plans.propose(task, current.requireCurrentUser().userId(), proposal));
  }
}

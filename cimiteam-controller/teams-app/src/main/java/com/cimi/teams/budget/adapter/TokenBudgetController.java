package com.cimi.teams.budget.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.budget.application.TokenBudgets;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
@RequestMapping("/api/v1/teams/{teamId}/token-budget")
public class TokenBudgetController {
  private final TokenBudgets budgets;
  private final CurrentUserResolver users;

  public TokenBudgetController(TokenBudgets budgets, CurrentUserResolver users) {
    this.budgets = budgets;
    this.users = users;
  }

  public record Update(long tokens, int expectedVersion, TokenBudgets.ExecutionLimits execution) {}

  @GetMapping
  public ApiResponse<TokenBudgets.Limit> read(
      @PathVariable("teamId") String team,
      @RequestParam(value = "rootTaskId", required = false) String root) {
    return ApiResponse.ok(budgets.read(team, root, users.requireCurrentUser().userId()));
  }

  @PutMapping
  public ApiResponse<TokenBudgets.Limit> update(
      @PathVariable("teamId") String team,
      @RequestParam(value = "rootTaskId", required = false) String root,
      @RequestBody Update input) {
    return ApiResponse.ok(
        budgets.set(
            team,
            root,
            input.tokens(),
            input.expectedVersion(),
            input.execution(),
            users.requireCurrentUser().userId()));
  }
}

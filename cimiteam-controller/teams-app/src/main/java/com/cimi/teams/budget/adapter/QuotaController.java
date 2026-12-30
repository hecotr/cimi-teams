package com.cimi.teams.budget.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.budget.application.TokenBudgets;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
public class QuotaController {
  private final TokenBudgets budgets;
  private final CurrentUserResolver users;

  public QuotaController(TokenBudgets budgets, CurrentUserResolver users) {
    this.budgets = budgets;
    this.users = users;
  }

  private String admin() {
    var u = users.requireCurrentUser();
    if (!u.hasRole(TeamsPrincipal.ROLE_SUPER_ADMIN))
      throw new BizException(CommonErrorCode.COMMON_4030);
    return u.userId();
  }

  @GetMapping("/api/v1/admin/quota")
  public ApiResponse<TokenBudgets.Quota> get() {
    admin();
    return ApiResponse.ok(budgets.quota());
  }

  @PutMapping("/api/v1/admin/quota")
  public ApiResponse<TokenBudgets.Quota> set(@RequestBody TokenBudgets.Quota input) {
    return ApiResponse.ok(budgets.configure(input, admin()));
  }
}

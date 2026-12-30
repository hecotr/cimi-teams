package com.cimi.teams.mailbox.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.mailbox.application.LeaseRecovery;
import com.cimi.teams.mailbox.application.WorkerProcesses;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
public class LeaseRecoveryController {
  private final WorkerProcesses processes;
  private final LeaseRecovery recovery;
  private final CurrentUserResolver users;

  public LeaseRecoveryController(
      WorkerProcesses processes, LeaseRecovery recovery, CurrentUserResolver users) {
    this.processes = processes;
    this.recovery = recovery;
    this.users = users;
  }

  @PostMapping("/api/v1/ops/reconcile")
  public ApiResponse<Integer> run() {
    return ApiResponse.ok(recovery.run(admin()));
  }

  @org.springframework.web.bind.annotation.GetMapping("/api/v1/ops/processes")
  public ApiResponse<java.util.List<WorkerProcesses.State>> list() {
    admin();
    return ApiResponse.ok(processes.list());
  }

  @PostMapping("/api/v1/ops/processes/{id}:stop")
  public ApiResponse<Boolean> stop(
      @org.springframework.web.bind.annotation.PathVariable("id") String id,
      @org.springframework.web.bind.annotation.RequestParam("reason") String reason) {
    processes.stop(id, reason, admin());
    return ApiResponse.ok(true);
  }

  private String admin() {
    var user = users.requireCurrentUser();
    if (!user.hasRole(TeamsPrincipal.ROLE_SUPER_ADMIN))
      throw new BizException(CommonErrorCode.COMMON_4030);
    return user.userId();
  }
}

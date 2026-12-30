package com.cimi.teams.org.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.org.api.TeamSummaryDto;
import com.cimi.teams.org.application.TeamGovernance;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/teams")
@ConditionalOnTeamsRole(TeamsRole.API)
public class TeamGovernanceController {
  private final TeamGovernance service;
  private final CurrentUserResolver users;

  public TeamGovernanceController(TeamGovernance service, CurrentUserResolver users) {
    this.service = service;
    this.users = users;
  }

  @PostMapping("/{id}:unarchive")
  public ApiResponse<TeamSummaryDto> restore(
      @PathVariable("id") String id, @RequestParam("version") int version) {
    var u = users.requireCurrentUser();
    return ApiResponse.ok(
        service.restore(id, u.userId(), u.hasRole(TeamsPrincipal.ROLE_SUPER_ADMIN), version));
  }

  @PostMapping("/{id}:transfer-owner")
  public ApiResponse<TeamSummaryDto> transfer(
      @PathVariable("id") String id,
      @RequestParam("userId") String target,
      @RequestParam("version") int version) {
    var u = users.requireCurrentUser();
    return ApiResponse.ok(
        service.transfer(
            id, target, u.userId(), u.hasRole(TeamsPrincipal.ROLE_SUPER_ADMIN), version));
  }

  @GetMapping("/{id}/versions:compare")
  public ApiResponse<TeamGovernance.Diff> compare(
      @PathVariable("id") String id,
      @RequestParam("from") String from,
      @RequestParam("to") String to) {
    var u = users.requireCurrentUser();
    return ApiResponse.ok(
        service.compare(id, from, to, u.userId(), u.hasRole(TeamsPrincipal.ROLE_SUPER_ADMIN)));
  }
}

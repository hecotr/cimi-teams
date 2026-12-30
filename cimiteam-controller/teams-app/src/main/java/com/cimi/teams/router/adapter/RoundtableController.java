package com.cimi.teams.router.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.router.application.RoundtableTurns;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
@RequestMapping("/api/v1/team-sessions/{id}/roundtable")
public class RoundtableController {
  private final RoundtableTurns turns;
  private final CurrentUserResolver users;

  public RoundtableController(RoundtableTurns turns, CurrentUserResolver users) {
    this.turns = turns;
    this.users = users;
  }

  @GetMapping
  public ApiResponse<RoundtableTurns.State> read(@PathVariable("id") String id) {
    return ApiResponse.ok(turns.read(id, users.requireCurrentUser().userId()));
  }

  @PostMapping("/stop")
  public ApiResponse<RoundtableTurns.State> stop(@PathVariable("id") String id) {
    return ApiResponse.ok(turns.stop(id, users.requireCurrentUser().userId()));
  }
}

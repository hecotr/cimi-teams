package com.cimi.teams.im.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.im.application.MessageActions;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
public class TeamDecisionController {
  private final MessageActions actions;
  private final CurrentUserResolver users;

  public TeamDecisionController(MessageActions actions, CurrentUserResolver users) {
    this.actions = actions;
    this.users = users;
  }

  @GetMapping("/api/v1/teams/{teamId}/decisions")
  public ApiResponse<List<MessageActions.Decision>> list(@PathVariable("teamId") String team) {
    return ApiResponse.ok(actions.decisions(team, users.requireCurrentUser().userId()));
  }
}

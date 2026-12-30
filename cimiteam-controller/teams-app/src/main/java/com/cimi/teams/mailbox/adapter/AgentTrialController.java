package com.cimi.teams.mailbox.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.mailbox.application.ReviewSubscriptions;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.task.api.TaskDto;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
public class AgentTrialController {
  private final ReviewSubscriptions service;
  private final CurrentUserResolver users;

  public AgentTrialController(ReviewSubscriptions service, CurrentUserResolver users) {
    this.service = service;
    this.users = users;
  }

  public record Input(String instruction) {}

  @PostMapping("/api/v1/teams/{team}/agents/{member}/trials")
  public ApiResponse<TaskDto> trial(
      @PathVariable("team") String team,
      @PathVariable("member") String member,
      @RequestHeader("Idempotency-Key") String key,
      @RequestBody Input input) {
    return ApiResponse.ok(
        service.trial(team, member, input.instruction(), key, users.requireCurrentUser().userId()));
  }
}

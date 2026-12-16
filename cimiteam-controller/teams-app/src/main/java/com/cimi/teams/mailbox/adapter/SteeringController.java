package com.cimi.teams.mailbox.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.mailbox.application.ActivationSteering;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
public class SteeringController {
  private final CurrentUserResolver users;
  private final ActivationSteering steering;

  public SteeringController(CurrentUserResolver users, ActivationSteering steering) {
    this.users = users;
    this.steering = steering;
  }

  @PostMapping("/api/v1/activations/{id}:steer")
  public ApiResponse<ActivationSteering.Result> steer(
      @PathVariable("id") String id, @RequestBody ActivationSteering.Request input) {
    return ApiResponse.ok(steering.queue(id, users.requireCurrentUser().userId(), input));
  }
}

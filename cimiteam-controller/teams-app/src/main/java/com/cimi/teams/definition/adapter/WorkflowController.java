package com.cimi.teams.definition.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.definition.api.CollabDefinitionDto;
import com.cimi.teams.definition.application.WorkflowPublisher;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
@RequestMapping("/api/v1/teams/{teamId}/collab-definition/versions")
public class WorkflowController {
  private final WorkflowPublisher publisher;
  private final CurrentUserResolver users;

  public WorkflowController(WorkflowPublisher publisher, CurrentUserResolver users) {
    this.publisher = publisher;
    this.users = users;
  }

  @PostMapping
  public ApiResponse<CollabDefinitionDto> publish(
      @PathVariable("teamId") String teamId, @RequestBody WorkflowPublisher.Publish input) {
    return ApiResponse.ok(publisher.publish(teamId, input, users.requireCurrentUser().userId()));
  }

  @GetMapping
  public ApiResponse<java.util.List<WorkflowPublisher.Revision>> history(
      @PathVariable("teamId") String teamId) {
    return ApiResponse.ok(publisher.history(teamId, users.requireCurrentUser().userId()));
  }
}

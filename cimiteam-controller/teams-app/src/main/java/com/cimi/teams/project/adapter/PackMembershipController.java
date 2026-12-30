package com.cimi.teams.project.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.project.application.PackMemberships;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
public class PackMembershipController {
  private final PackMemberships memberships;
  private final CurrentUserResolver users;

  public PackMembershipController(PackMemberships memberships, CurrentUserResolver users) {
    this.memberships = memberships;
    this.users = users;
  }

  @PutMapping("/api/v1/projects/{id}/pack-members")
  public ApiResponse<PackMemberships.Result> sync(
      @PathVariable("id") String id, @RequestBody PackMemberships.Snapshot snapshot) {
    return ApiResponse.ok(memberships.sync(id, snapshot, users.requireCurrentUser().userId()));
  }
}

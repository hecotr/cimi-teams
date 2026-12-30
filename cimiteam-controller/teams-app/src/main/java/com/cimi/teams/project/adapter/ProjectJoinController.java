package com.cimi.teams.project.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.project.api.SharedProjectDto;
import com.cimi.teams.project.application.ProjectJoinRequests;
import com.cimi.teams.project.application.ProjectJoinRequests.Pending;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@ConditionalOnTeamsRole(TeamsRole.API)
public class ProjectJoinController {
  private final ProjectJoinRequests requests;
  private final CurrentUserResolver users;

  public ProjectJoinController(ProjectJoinRequests requests, CurrentUserResolver users) {
    this.requests = requests;
    this.users = users;
  }

  private String actor() {
    return users.requireCurrentUser().userId();
  }

  @GetMapping("/shared-projects")
  public ApiResponse<List<SharedProjectDto>> discover() {
    return ApiResponse.ok(requests.discover(actor()));
  }

  @PostMapping("/shared-projects/{id}/requests")
  public ApiResponse<Void> request(@PathVariable("id") String id) {
    requests.request(actor(), id);
    return ApiResponse.ok();
  }

  @GetMapping("/projects/{id}/join-requests")
  public ApiResponse<List<Pending>> pending(@PathVariable("id") String id) {
    return ApiResponse.ok(requests.pending(actor(), id));
  }

  @PostMapping("/projects/{id}/join-requests/{requestId}:approve")
  public ApiResponse<Void> approve(
      @PathVariable("id") String id, @PathVariable("requestId") String requestId) {
    requests.decide(actor(), id, requestId, true);
    return ApiResponse.ok();
  }

  @PostMapping("/projects/{id}/join-requests/{requestId}:decline")
  public ApiResponse<Void> decline(
      @PathVariable("id") String id, @PathVariable("requestId") String requestId) {
    requests.decide(actor(), id, requestId, false);
    return ApiResponse.ok();
  }
}

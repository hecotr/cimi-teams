package com.cimi.teams.grant.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.grant.application.ResourceGrants;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
@RequestMapping("/api/v1/teams/{team}/resource-grants")
public class ResourceGrantController {
  private final ResourceGrants grants;
  private final CurrentUserResolver users;

  public ResourceGrantController(ResourceGrants grants, CurrentUserResolver users) {
    this.grants = grants;
    this.users = users;
  }

  @PostMapping
  public ApiResponse<String> grant(
      @PathVariable("team") String team, @RequestBody ResourceGrants.Input input) {
    return ApiResponse.ok(grants.grant(team, input, users.requireCurrentUser().userId()));
  }

  @GetMapping
  public ApiResponse<List<ResourceGrants.Grant>> list(
      @PathVariable("team") String team,
      @RequestParam(value = "taskId", required = false) String task,
      @RequestParam(value = "memberId", required = false) String member) {
    return ApiResponse.ok(grants.list(team, task, member, users.requireCurrentUser().userId()));
  }

  @GetMapping("/{id}/members")
  public ApiResponse<List<String>> members(
      @PathVariable("team") String team,
      @PathVariable("id") String id,
      @RequestParam(value = "taskId", required = false) String task) {
    return ApiResponse.ok(grants.members(team, id, task, users.requireCurrentUser().userId()));
  }

  @GetMapping("/tasks/{task}")
  public ApiResponse<ResourceGrants.Scope> scope(
      @PathVariable("team") String team, @PathVariable("task") String task) {
    return ApiResponse.ok(grants.scope(team, task, users.requireCurrentUser().userId()));
  }

  public record Narrow(List<String> grantIds, Integer version) {}

  @PutMapping("/tasks/{task}")
  public ApiResponse<Void> narrow(
      @PathVariable("team") String team,
      @PathVariable("task") String task,
      @RequestBody Narrow input) {
    grants.narrow(
        team, task, input.grantIds(), input.version(), users.requireCurrentUser().userId());
    return ApiResponse.ok(null);
  }

  @DeleteMapping("/{id}")
  public ApiResponse<Void> revoke(
      @PathVariable("team") String team, @PathVariable("id") String id) {
    grants.revoke(team, id, users.requireCurrentUser().userId());
    return ApiResponse.ok(null);
  }
}

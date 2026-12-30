package com.cimi.teams.admin.adapter;

import com.cimi.teams.admin.application.AdminOperations;
import com.cimi.teams.admin.application.Interventions;
import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.grant.api.GrantAdministration;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.task.api.TaskDto;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
@ConditionalOnTeamsRole(TeamsRole.API)
public class GovernanceController {
  private final AdminOperations ops;
  private final CurrentUserResolver users;

  private final Interventions interventions;

  public GovernanceController(
      AdminOperations ops, CurrentUserResolver users, Interventions interventions) {
    this.interventions = interventions;
    this.ops = ops;
    this.users = users;
  }

  @GetMapping("/teams")
  public ApiResponse<List<AdminOperations.Overview>> teams() {
    return ApiResponse.ok(ops.teams(users.requireCurrentUser()));
  }

  @GetMapping("/grants")
  public ApiResponse<List<GrantAdministration.Entry>> grants() {
    return ApiResponse.ok(ops.grants(users.requireCurrentUser()));
  }

  @PostMapping("/grants/{type}/{id}:revoke")
  public ApiResponse<Boolean> revoke(
      @PathVariable("type") GrantAdministration.Type type,
      @PathVariable("id") String id,
      @RequestParam("teamId") String team,
      @RequestParam("reason") String reason) {
    ops.revoke(type, id, team, reason, users.requireCurrentUser());
    return ApiResponse.ok(true);
  }

  @GetMapping("/tasks/{id}")
  public ApiResponse<TaskDto> task(@PathVariable("id") String id) {
    return ApiResponse.ok(ops.task(id, users.requireCurrentUser()));
  }

  @PostMapping("/tasks/{id}/{action}")
  public ApiResponse<TaskDto> control(
      @PathVariable("id") String id,
      @PathVariable("action") AdminOperations.Action action,
      @RequestParam("version") int version,
      @RequestParam("reason") String reason) {
    return ApiResponse.ok(ops.control(id, action, reason, version, users.requireCurrentUser()));
  }

  @GetMapping("/interventions")
  public ApiResponse<List<Interventions.Pending>> pending() {
    return ApiResponse.ok(interventions.pending(users.requireCurrentUser()));
  }

  @PostMapping("/tasks/{id}/interventions")
  public ApiResponse<String> request(
      @PathVariable("id") String id, @RequestParam("reason") String reason) {
    return ApiResponse.ok(interventions.request(id, reason, users.requireCurrentUser()));
  }

  @PostMapping("/interventions/{id}")
  public ApiResponse<Boolean> review(
      @PathVariable("id") String id,
      @RequestParam("decision") Interventions.Decision decision,
      @RequestParam("note") String note) {
    interventions.review(id, decision, note, users.requireCurrentUser());
    return ApiResponse.ok(true);
  }
}

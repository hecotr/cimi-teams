package com.cimi.teams.teamhandoff.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.teamhandoff.application.TaskAssistance;
import com.cimi.teams.teamhandoff.application.TaskAssistance.Decision;
import com.cimi.teams.teamhandoff.application.TaskAssistance.Invite;
import com.cimi.teams.teamhandoff.application.TaskAssistance.View;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
@RequestMapping("/api/v1")
public class TaskAssistanceController {
  private final CurrentUserResolver users;
  private final TaskAssistance service;

  public TaskAssistanceController(CurrentUserResolver users, TaskAssistance service) {
    this.users = users;
    this.service = service;
  }

  private String actor() {
    return users.requireCurrentUser().userId();
  }

  @GetMapping("/teams/{team}/tasks/{task}/assistance")
  public ApiResponse<List<View>> sent(
      @PathVariable("team") String team, @PathVariable("task") String task) {
    return ApiResponse.ok(service.sent(actor(), team, task));
  }

  @PostMapping("/teams/{team}/tasks/{task}/assistance")
  public ApiResponse<View> invite(
      @PathVariable("team") String team,
      @PathVariable("task") String task,
      @Valid @RequestBody Invite input) {
    return ApiResponse.ok(service.invite(actor(), team, task, input));
  }

  @PostMapping("/teams/{team}/tasks/{task}/assistance/{id}")
  public ApiResponse<View> end(
      @PathVariable("team") String team,
      @PathVariable("task") String task,
      @PathVariable("id") String id,
      @Valid @RequestBody Decision input) {
    return ApiResponse.ok(service.end(actor(), team, task, id, input));
  }

  @GetMapping("/projects/{project}/task-assistance")
  public ApiResponse<List<View>> incoming(@PathVariable("project") String project) {
    return ApiResponse.ok(service.incoming(actor(), project));
  }

  @PostMapping("/projects/{project}/task-assistance/{id}")
  public ApiResponse<View> reply(
      @PathVariable("project") String project,
      @PathVariable("id") String id,
      @Valid @RequestBody Decision input) {
    return ApiResponse.ok(service.reply(actor(), project, id, input));
  }
}

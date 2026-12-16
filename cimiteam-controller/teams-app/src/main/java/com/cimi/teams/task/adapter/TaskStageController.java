package com.cimi.teams.task.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.task.application.TaskStages;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
@RequestMapping("/api/v1")
public class TaskStageController {
  private final TaskStages stages;
  private final CurrentUserResolver users;

  public TaskStageController(TaskStages stages, CurrentUserResolver users) {
    this.stages = stages;
    this.users = users;
  }

  @GetMapping("/tasks/{taskId}/stage")
  public ApiResponse<TaskStages.View> read(@PathVariable("taskId") String id) {
    return ApiResponse.ok(stages.read(id, users.requireCurrentUser().userId()));
  }

  public record SkipRequest(String reason) {}

  @PostMapping("/tasks/{taskId}/stage/skip-hook")
  public ApiResponse<TaskStages.View> skipHook(
      @PathVariable("taskId") String id,
      @RequestParam("revision") int revision,
      @org.springframework.web.bind.annotation.RequestBody SkipRequest request) {
    return ApiResponse.ok(
        stages.skipHook(id, revision, request.reason(), users.requireCurrentUser().userId()));
  }

  @PostMapping("/tasks/{taskId}/stage/{action}")
  public ApiResponse<TaskStages.View> move(
      @PathVariable("taskId") String id,
      @PathVariable("action") TaskStages.Action action,
      @RequestParam("revision") int revision) {
    return ApiResponse.ok(stages.move(id, action, revision, users.requireCurrentUser().userId()));
  }

  @GetMapping("/teams/{teamId}/workbench/stages")
  public ApiResponse<java.util.List<TaskStages.StageSummary>> board(
      @PathVariable("teamId") String team) {
    return ApiResponse.ok(stages.board(team, users.requireCurrentUser().userId()));
  }
}

package com.cimi.teams.task.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.task.api.TaskDto;
import com.cimi.teams.task.application.TaskMaintenance;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/tasks")
@ConditionalOnTeamsRole(TeamsRole.API)
public class TaskMaintenanceController {
  private final TaskMaintenance service;
  private final CurrentUserResolver users;

  public TaskMaintenanceController(TaskMaintenance service, CurrentUserResolver users) {
    this.service = service;
    this.users = users;
  }

  @GetMapping("/{id}/labels")
  public ApiResponse<List<String>> labels(@PathVariable("id") String id) {
    return ApiResponse.ok(service.labels(id, users.requireCurrentUser().userId()));
  }

  @PutMapping("/{id}/labels")
  public ApiResponse<List<String>> labels(
      @PathVariable("id") String id,
      @RequestBody List<String> labels,
      @RequestParam("version") int version) {
    return ApiResponse.ok(service.labels(id, labels, version, users.requireCurrentUser().userId()));
  }

  @PostMapping("/{id}:move")
  public ApiResponse<TaskDto> move(
      @PathVariable("id") String id,
      @RequestParam("parentId") String parent,
      @RequestParam("version") int version) {
    return ApiResponse.ok(service.move(id, parent, version, users.requireCurrentUser().userId()));
  }

  @PostMapping("/{id}:reopen")
  public ApiResponse<TaskDto> reopen(
      @PathVariable("id") String id, @RequestParam("version") int version) {
    return ApiResponse.ok(service.reopen(id, version, users.requireCurrentUser().userId()));
  }
}

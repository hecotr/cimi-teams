package com.cimi.teams.routine.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.routine.application.RoutineSpec;
import com.cimi.teams.routine.application.Routines;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/projects/{project}/routines")
@ConditionalOnTeamsRole(TeamsRole.API)
public class RoutineController {
  private final Routines routines;
  private final CurrentUserResolver users;

  public RoutineController(Routines routines, CurrentUserResolver users) {
    this.routines = routines;
    this.users = users;
  }

  private String owner() {
    return users.requireCurrentUser().userId();
  }

  @GetMapping
  public ApiResponse<List<Routines.View>> list(@PathVariable("project") String project) {
    return ApiResponse.ok(routines.list(project, owner()));
  }

  @PostMapping("/preview")
  public ApiResponse<Routines.Preview> preview(
      @PathVariable("project") String project, @RequestBody RoutineSpec spec) {
    return ApiResponse.ok(routines.preview(project, owner(), spec));
  }

  @PostMapping
  public ApiResponse<Routines.Rule> draft(
      @PathVariable("project") String project, @RequestBody Routines.Draft draft) {
    return ApiResponse.ok(routines.save(project, owner(), null, draft));
  }

  @PutMapping("/{id}")
  public ApiResponse<Routines.Rule> edit(
      @PathVariable("project") String project,
      @PathVariable("id") String id,
      @RequestBody Routines.Draft draft) {
    return ApiResponse.ok(routines.save(project, owner(), id, draft));
  }

  @PostMapping("/{id}/status")
  public ApiResponse<Routines.Rule> change(
      @PathVariable("project") String project,
      @PathVariable("id") String id,
      @RequestBody Routines.Change change) {
    return ApiResponse.ok(routines.change(project, owner(), id, change));
  }

  @PostMapping("/{id}/runs")
  public ApiResponse<Routines.Receipt> trigger(
      @PathVariable("project") String project,
      @PathVariable("id") String id,
      @RequestBody Routines.Trigger trigger) {
    return ApiResponse.ok(routines.trigger(project, owner(), id, trigger));
  }
}

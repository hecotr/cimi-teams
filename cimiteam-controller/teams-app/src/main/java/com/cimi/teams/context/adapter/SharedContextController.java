package com.cimi.teams.context.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.context.api.ContextItemDto;
import com.cimi.teams.context.application.SharedContext;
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
@RequestMapping("/api/v1/teams/{teamId}/shared-context")
public class SharedContextController {
  private final SharedContext shared;
  private final CurrentUserResolver users;

  public SharedContextController(SharedContext shared, CurrentUserResolver users) {
    this.shared = shared;
    this.users = users;
  }

  @GetMapping
  public ApiResponse<List<ContextItemDto>> list(
      @PathVariable("teamId") String team,
      @RequestParam(value = "taskId", required = false) String task) {
    return ApiResponse.ok(shared.list(team, task, users.requireCurrentUser().userId()));
  }

  @PostMapping
  public ApiResponse<ContextItemDto> create(
      @PathVariable("teamId") String team,
      @RequestParam(value = "taskId", required = false) String task,
      @RequestBody SharedContext.Entry entry) {
    return ApiResponse.ok(shared.create(team, task, entry, users.requireCurrentUser().userId()));
  }

  @PutMapping("/{id}")
  public ApiResponse<ContextItemDto> update(
      @PathVariable("teamId") String team,
      @RequestParam(value = "taskId", required = false) String task,
      @PathVariable("id") String id,
      @RequestParam("version") int version,
      @RequestBody SharedContext.Entry entry) {
    return ApiResponse.ok(
        shared.update(team, task, id, version, entry, users.requireCurrentUser().userId()));
  }

  @DeleteMapping("/{id}")
  public ApiResponse<Boolean> remove(
      @PathVariable("teamId") String team,
      @RequestParam(value = "taskId", required = false) String task,
      @PathVariable("id") String id,
      @RequestParam("version") int version) {
    shared.remove(team, task, id, version, users.requireCurrentUser().userId());
    return ApiResponse.ok(true);
  }
}

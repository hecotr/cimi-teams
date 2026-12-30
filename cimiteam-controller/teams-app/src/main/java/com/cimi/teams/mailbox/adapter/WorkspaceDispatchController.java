package com.cimi.teams.mailbox.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.mailbox.application.WorkspaceDispatch;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
@RequestMapping("/api/v1/projects/{project}/dispatch")
public class WorkspaceDispatchController {
  private final WorkspaceDispatch dispatch;
  private final CurrentUserResolver users;

  public WorkspaceDispatchController(WorkspaceDispatch dispatch, CurrentUserResolver users) {
    this.dispatch = dispatch;
    this.users = users;
  }

  @GetMapping
  public ApiResponse<WorkspaceDispatch.Snapshot> get(@PathVariable String project) {
    return ApiResponse.ok(dispatch.read(project, users.requireCurrentUser().userId()));
  }

  @PutMapping
  public ApiResponse<WorkspaceDispatch.Limits> set(
      @PathVariable String project, @RequestBody WorkspaceDispatch.Limits limits) {
    return ApiResponse.ok(dispatch.save(project, users.requireCurrentUser().userId(), limits));
  }

  public record Cancel(int version) {}

  @PostMapping("/queue/{item}:cancel")
  public ApiResponse<Boolean> cancel(
      @PathVariable String project, @PathVariable String item, @RequestBody Cancel input) {
    dispatch.cancel(project, item, input.version(), users.requireCurrentUser().userId());
    return ApiResponse.ok(true);
  }
}

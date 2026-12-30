package com.cimi.teams.integration.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.integration.application.OpenApps;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
@RequestMapping("/api/v1")
public class OpenAppController {
  private final OpenApps apps;
  private final CurrentUserResolver users;
  private static final String APPS = "/teams/{teamId}/open-apps";

  public OpenAppController(OpenApps apps, CurrentUserResolver users) {
    this.apps = apps;
    this.users = users;
  }

  public record Create(String name) {}

  @PostMapping(APPS)
  public ApiResponse<OpenApps.Issued> issue(
      @PathVariable("teamId") String team, @RequestBody Create input) {
    return ApiResponse.ok(apps.issue(team, users.requireCurrentUser().userId(), input.name()));
  }

  @GetMapping(APPS)
  public ApiResponse<List<OpenApps.App>> list(@PathVariable("teamId") String team) {
    return ApiResponse.ok(apps.list(team, users.requireCurrentUser().userId()));
  }

  @DeleteMapping(APPS + "/{id}")
  public ApiResponse<Boolean> revoke(
      @PathVariable("teamId") String team, @PathVariable("id") String id) {
    return ApiResponse.ok(apps.revoke(team, users.requireCurrentUser().userId(), id));
  }

  @GetMapping(APPS + "/{id}/calls")
  public ApiResponse<List<OpenApps.Call>> calls(
      @PathVariable("teamId") String team, @PathVariable("id") String id) {
    return ApiResponse.ok(apps.calls(team, users.requireCurrentUser().userId(), id));
  }

  @GetMapping("/open/events")
  public ApiResponse<List<OpenApps.Event>> read(
      @RequestHeader(value = "X-Teams-Key", required = false) String key,
      @RequestParam(value = "after", defaultValue = "0") long after) {
    return ApiResponse.ok(apps.read(key, after));
  }
}

package com.cimi.teams.integration.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.integration.application.PackService;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
@RequestMapping("/api/v1/pack/delegations")
public class PackController {
  private final PackService pack;
  private final CurrentUserResolver users;

  public PackController(PackService pack, CurrentUserResolver users) {
    this.pack = pack;
    this.users = users;
  }

  @PostMapping
  public ApiResponse<PackService.Link> delegate(@RequestBody PackService.Request input) {
    return ApiResponse.ok(pack.delegate(input, users.requireCurrentUser().userId()));
  }

  @GetMapping("/{id}")
  public ApiResponse<PackService.Status> status(@PathVariable("id") String id) {
    return ApiResponse.ok(pack.status(id, users.requireCurrentUser().userId()));
  }

  @GetMapping("/{id}/events")
  public ApiResponse<List<PackService.Event>> events(
      @PathVariable("id") String id,
      @RequestParam(value = "after", defaultValue = "0") long after) {
    return ApiResponse.ok(pack.events(id, after, users.requireCurrentUser().userId()));
  }

  @PostMapping("/{id}/decisions")
  public ApiResponse<PackService.Result> decide(
      @PathVariable("id") String id, @RequestBody PackService.Decision input) {
    return ApiResponse.ok(pack.decide(id, input, users.requireCurrentUser().userId()));
  }

  @PostMapping("/{id}/control/{action}")
  public ApiResponse<PackService.Status> control(
      @PathVariable("id") String id,
      @PathVariable("action") PackService.Control action,
      @RequestParam(value = "reason", required = false) String reason,
      @RequestParam("version") int version) {
    return ApiResponse.ok(
        pack.control(id, action, reason, version, users.requireCurrentUser().userId()));
  }
}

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
@RequestMapping("/api/v1/pack")
public class PackController {
  private final PackService pack;
  private final CurrentUserResolver users;

  public PackController(PackService pack, CurrentUserResolver users) {
    this.pack = pack;
    this.users = users;
  }

  @PostMapping("/teams/{teamId}/enable")
  public ApiResponse<PackService.Team> enable(
      @PathVariable("teamId") String team,
      @RequestParam("packProject") String project,
      @RequestParam("teamVersionId") String version) {
    return ApiResponse.ok(pack.enable(project, team, version, users.requireCurrentUser().userId()));
  }

  @PostMapping("/teams/{teamId}/disable")
  public ApiResponse<Boolean> disable(
      @PathVariable("teamId") String team, @RequestParam("packProject") String project) {
    return ApiResponse.ok(pack.disable(project, team, users.requireCurrentUser().userId()));
  }

  @GetMapping("/teams")
  public ApiResponse<List<PackService.Team>> teams(@RequestParam("packProject") String project) {
    return ApiResponse.ok(pack.teams(project, users.requireCurrentUser().userId()));
  }

  @PostMapping("/delegations/{id}/messages")
  public ApiResponse<com.cimi.teams.im.api.MessageDto> send(
      @PathVariable("id") String id, @RequestBody PackService.Message input) {
    return ApiResponse.ok(pack.send(id, input, users.requireCurrentUser().userId()));
  }

  @PostMapping("/delegations/{id}/todos/{todoId}/decisions")
  public ApiResponse<com.cimi.teams.approval.api.HumanTodoDto> decideTodo(
      @PathVariable("id") String id,
      @PathVariable("todoId") String todoId,
      @RequestBody PackService.TodoDecision input) {
    return ApiResponse.ok(pack.decideTodo(id, todoId, input, users.requireCurrentUser().userId()));
  }

  @PostMapping("/delegations")
  public ApiResponse<PackService.Link> delegate(@RequestBody PackService.Request input) {
    return ApiResponse.ok(pack.delegate(input, users.requireCurrentUser().userId()));
  }

  @GetMapping("/delegations/{id}")
  public ApiResponse<PackService.Status> status(@PathVariable("id") String id) {
    return ApiResponse.ok(pack.status(id, users.requireCurrentUser().userId()));
  }

  @GetMapping("/delegations/{id}/events")
  public ApiResponse<List<PackService.Event>> events(
      @PathVariable("id") String id,
      @RequestParam(value = "after", defaultValue = "0") long after) {
    return ApiResponse.ok(pack.events(id, after, users.requireCurrentUser().userId()));
  }

  @PostMapping("/delegations/{id}/decisions")
  public ApiResponse<PackService.Result> decide(
      @PathVariable("id") String id, @RequestBody PackService.Decision input) {
    return ApiResponse.ok(pack.decide(id, input, users.requireCurrentUser().userId()));
  }

  @PostMapping("/delegations/{id}/control/{action}")
  public ApiResponse<PackService.Status> control(
      @PathVariable("id") String id,
      @PathVariable("action") PackService.Control action,
      @RequestParam(value = "reason", required = false) String reason,
      @RequestParam("version") int version) {
    return ApiResponse.ok(
        pack.control(id, action, reason, version, users.requireCurrentUser().userId()));
  }
}
